package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Transactional, evidence-bounded mesh adaptation. Original vertices stay at their
 * original indices; only witnessed convex polygons crossing a weight knot are split. */
public final class MeshSkinner {
    private MeshSkinner() {}
    public enum Status { SUCCESS, PENDING, REJECTED, BUDGET }
    public record Metrics(int sourceVertices,int outputVertices,int sourceFaces,int outputFaces,
                          int splitFaces,int affectedVertices,int maxInfluences,double maxWeightError,
                          double maxBindPositionError,double maxBindNormalError,double maxAreaError) {}
    /** Original face index per output face, and edge lineage per appended vertex (indices
     * refer to earlier output vertices, never generated external geometry). */
    public record EdgeOrigin(int vertex,int first,int second,double fraction) {}
    public record Result(Status status,Optional<Mesh> mesh,Optional<Metrics> metrics,
                         List<Integer> sourceFaces,List<EdgeOrigin> edgeOrigins,
                         SnapshotFingerprint source,String targetRigDigest,String reason) {
        public Result {
            mesh=Objects.requireNonNull(mesh);metrics=Objects.requireNonNull(metrics);
            sourceFaces=List.copyOf(sourceFaces);edgeOrigins=List.copyOf(edgeOrigins);
            if((status==Status.SUCCESS)!=mesh.isPresent()||mesh.isPresent()!=metrics.isPresent()
                    ||mesh.isEmpty()&&(!sourceFaces.isEmpty()||!edgeOrigins.isEmpty()))
                throw new IllegalArgumentException("non-atomic mesh result");
        }
    }
    private static final double EPS=1e-8;
    private static final int MAX_VERTICES=200_000,MAX_FACES=100_000,MAX_CORNERS=1_000_000;
    private static final Evidence GENERATED=new Evidence(Evidence.Origin.INFERRED,"efpi:mesh","witnessed segment projection / edge interpolation");
    private static final class Stop extends IllegalArgumentException {
        final Status status; Stop(Status s,String m){super(m);status=s;}
    }
    private static void require(boolean b,Status s,String m){if(!b)throw new Stop(s,m);}
    private record Edge(String parent,String child) {}
    private record Knot(double t,String id) {}
    private record Group(Edge edge,String owner,List<Integer> faces,Vec3 start,Vec3 axis,double length,List<Knot> knots) {
        double project(Vec3 p){return p.subtract(start).dot(axis)/length;}
        // Local transition around each virtual pivot, bounded by neighbouring
        // joint spacing. Center is an explicit 50/50 deformation sample.
        double halfWidth(int i){
            double before=knots.get(i).t()-knots.get(i-1).t();
            double after=(i+1<knots.size()?knots.get(i+1).t():1)-knots.get(i).t();
            return .25*Math.min(before,after);
        }
        List<Double> planes(){
            List<Double> p=new ArrayList<>();
            for(int i=1;i<knots.size();i++){
                double t=knots.get(i).t(),w=halfWidth(i);
                p.add(t-w);p.add(t);p.add(t+w);
            }
            return p;
        }
        Mesh.Skin skin(Vec3 p){
            double t=project(p);
            for(int i=1;i<knots.size();i++){
                Knot a=knots.get(i-1),b=knots.get(i);
                double w=halfWidth(i),lo=b.t()-w,hi=b.t()+w;
                if(t<=lo)return rigid(a.id());
                if(t<hi){
                    double f=Math.max(0,Math.min(1,(t-lo)/(hi-lo)));
                    if(f<=1e-12)return rigid(a.id());if(f>=1-1e-12)return rigid(b.id());
                    return new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence(a.id(),1-f),new Mesh.Influence(b.id(),f)),GENERATED);
                }
            }
            return rigid(knots.get(knots.size()-1).id());
        }
    }
    private record Cut(int a,int b,int plane) {}
    public static Result build(ModelSnapshot source,RigAugmenter.Result augmentation){
        Objects.requireNonNull(source);Objects.requireNonNull(augmentation);
        SnapshotFingerprint fingerprint=SnapshotFingerprint.of(source);
        try{return compute(source,augmentation,fingerprint);}
        catch(Stop e){return failed(e.status,fingerprint,e.getMessage());}
        catch(IllegalArgumentException|ArithmeticException e){return failed(Status.REJECTED,fingerprint,String.valueOf(e.getMessage()));}
    }
    private static Result failed(Status s,SnapshotFingerprint fp,String reason){
        return new Result(s,Optional.empty(),Optional.empty(),List.of(),List.of(),fp,"",reason);
    }
    private static Mesh.Skin rigid(String id){
        return new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence(id,1)),GENERATED);
    }
    private static boolean near(Vec3 a,Vec3 b){return a.subtract(b).length()<=EPS*Math.max(1,Math.max(a.length(),b.length()));}
    private static boolean near(AffineTransform a,AffineTransform b){
        return near(a.columnX(),b.columnX())&&near(a.columnY(),b.columnY())&&near(a.columnZ(),b.columnZ())&&near(a.translation(),b.translation());
    }
    private static List<Group> validate(ModelSnapshot s,RigAugmenter.Result a,Rig r){
        Rig old=s.rig();
        require(a.original()==s,Status.REJECTED,"augmentation snapshot identity mismatch");
        Map<String,RigAugmenter.Virtual> extra=new HashMap<>();
        Map<Edge,List<RigAugmenter.Virtual>> edges=new LinkedHashMap<>();
        for(var v:a.virtuals()){
            require(v!=null&&v.id()!=null&&v.parent()!=null&&v.child()!=null&&v.position()!=null&&v.geometryOwner()!=null,
                    Status.REJECTED,"missing virtual provenance");
            require(!old.byId().containsKey(v.id())&&extra.putIfAbsent(v.id(),v)==null&&r.byId().containsKey(v.id()),Status.REJECTED,"invalid virtual identity");
            var child=old.byId().get(v.child());var parent=old.byId().get(v.parent());
            require(child!=null&&parent!=null&&(v.terminal()?v.parent().equals(v.child())&&old.children().get(v.parent()).isEmpty():child.parentId().equals(Optional.of(v.parent()))),Status.REJECTED,"not an original edge or leaf");
            require(Double.isFinite(v.fraction())&&v.fraction()>EPS&&v.fraction()<1-EPS,Status.REJECTED,"invalid virtual fraction");
            Vec3 p=old.modelBind().get(v.parent()).translation(),q=v.terminalEnd().orElseGet(()->old.modelBind().get(v.child()).translation());
            require(near(p.add(q.subtract(p).scale(v.fraction())),v.position()),Status.REJECTED,"virtual off original edge");
            var m=r.modelBind().get(v.id());var basis=old.modelBind().get(v.parent());
            require(r.byId().get(v.id()).role()==Rig.Role.JOINT&&r.byId().get(v.id()).evidence().origin()==Evidence.Origin.VIRTUAL
                    &&near(m,AffineTransform.fromColumns(basis.columnX(),basis.columnY(),basis.columnZ(),v.position())),Status.REJECTED,"virtual bind/basis mismatch");
            if(v.terminal()){
                var e=TerminalGeometry.inspect(s,v.parent());
                require(e.independent()&&e.candidate().isPresent()&&e.candidate().orElseThrow().end().equals(v.terminalEnd().orElseThrow())
                        &&v.geometryOwner().equals(v.parent())&&e.candidate().orElseThrow().faces().equals(v.faceIndices()),Status.PENDING,"terminal witness not reproduced");
            }else{
                var w=SegmentGeometry.witness(s,v.parent(),v.child(),v.position());
                require(w.isPresent()&&w.orElseThrow().owner().equals(v.geometryOwner())&&w.orElseThrow().faces().equals(v.faceIndices()),Status.PENDING,"geometry witness not reproduced");
            }
            edges.computeIfAbsent(new Edge(v.parent(),v.child()),k->new ArrayList<>()).add(v);
        }
        Set<String> ids=new HashSet<>(old.byId().keySet());ids.addAll(extra.keySet());
        require(ids.equals(r.byId().keySet()),Status.REJECTED,"expanded joint set mismatch");
        for(var j:old.joints()){
            var n=r.byId().get(j.id());
            require(n.role()==j.role()&&n.name().equals(j.name())&&n.evidence().equals(j.evidence())
                    &&near(old.modelBind().get(j.id()),r.modelBind().get(j.id())),Status.REJECTED,"original bind/identity changed");
            var inserted=j.parentId().map(p->edges.getOrDefault(new Edge(p,j.id()),List.of())).orElse(List.of());
            String parent=j.parentId().orElse(null);double previous=0;
            for(var v:inserted.stream().sorted(Comparator.comparingDouble(RigAugmenter.Virtual::fraction)).toList()){
                require(v.fraction()-previous>EPS&&r.byId().get(v.id()).parentId().equals(Optional.ofNullable(parent)),Status.REJECTED,"virtual chain order mismatch");
                parent=v.id();previous=v.fraction();
            }
            require(n.parentId().equals(Optional.ofNullable(parent)),Status.REJECTED,"original ancestry changed");
        }
        List<Group> groups=new ArrayList<>();Set<Integer> occupied=new HashSet<>();
        for(var entry:edges.entrySet()){
            Edge edge=entry.getKey();
            var vs=entry.getValue();var first=vs.get(0);
            // Multiple knots are supported on the SAME closed component; independently
            // owned components on the same original edge require a later influence plan.
            require(vs.stream().allMatch(v->v.geometryOwner().equals(first.geometryOwner())&&v.faceIndices().equals(first.faceIndices())),
                    Status.PENDING,"multiple independent components on one edge");
            for(int face:first.faceIndices())require(occupied.add(face),Status.PENDING,"overlapping segment witnesses");
            if(first.terminal()){
                String prev=edge.parent();double fraction=0;
                for(var v:vs.stream().sorted(Comparator.comparingDouble(RigAugmenter.Virtual::fraction)).toList()){
                    require(v.terminalEnd().equals(first.terminalEnd())&&v.fraction()>fraction+EPS&&r.byId().get(v.id()).parentId().equals(Optional.of(prev)),Status.REJECTED,"terminal chain mismatch");
                    prev=v.id();fraction=v.fraction();
                }
                require(r.children().get(prev).isEmpty(),Status.REJECTED,"unexpected terminal descendants");
            }
            boolean forward=first.geometryOwner().equals(edge.parent());
            require(forward||first.geometryOwner().equals(edge.child()),Status.REJECTED,"unrelated witness owner");
            Vec3 start=old.modelBind().get(forward?edge.parent():edge.child()).translation();
            Vec3 end=first.terminalEnd().orElseGet(()->old.modelBind().get(forward?edge.child():edge.parent()).translation());
            Vec3 d=end.subtract(start);double len=d.length();
            require(len>EPS,Status.REJECTED,"zero segment");
            List<Knot> knots=new ArrayList<>();knots.add(new Knot(0,first.geometryOwner()));
            for(var v:vs)knots.add(new Knot(forward?v.fraction():1-v.fraction(),v.id()));
            knots.sort(Comparator.comparingDouble(Knot::t));
            for(int i=1;i<knots.size();i++)require(knots.get(i).t()-knots.get(i-1).t()>16*EPS && 1-knots.get(i).t()>16*EPS,Status.PENDING,"unresolved narrow transition");
            groups.add(new Group(edge,first.geometryOwner(),first.faceIndices(),start,d.normalized(),len,List.copyOf(knots)));
        }
        return groups;
    }
    private static Result compute(ModelSnapshot s,RigAugmenter.Result a,SnapshotFingerprint fingerprint){
        require(a.status()==RigAugmenter.Status.SUCCESS,Status.PENDING,"augmentation not successful");
        require(s.sourceFrame().value().isPresent()&&s.mesh().value().isPresent(),Status.PENDING,"unresolved mesh/frame");
        Mesh raw=s.mesh().value().orElseThrow();Rig rig=a.rig().orElseThrow();
        require(!raw.vertices().isEmpty()&&!raw.faces().isEmpty(),Status.PENDING,"empty observed mesh");
        require(raw.vertices().size()<=MAX_VERTICES&&raw.faces().size()<=MAX_FACES,Status.BUDGET,"input mesh budget");
        long corners=raw.faces().stream().mapToLong(f->f.indices().size()).sum();
        require(corners<=MAX_CORNERS,Status.BUDGET,"input corner budget");
        List<Group> groups=validate(s,a,rig);
        Map<Integer,Group> faceGroup=new HashMap<>();
        groups.forEach(g->g.faces().forEach(i->faceGroup.put(i,g)));
        List<Mesh.Vertex> vertices=new ArrayList<>(raw.vertices());
        List<Set<String>> owners=new ArrayList<>();for(int i=0;i<vertices.size();i++)owners.add(new HashSet<>());
        Map<Integer,Group> assigned=new HashMap<>();
        Map<Vec3,Group> witnessedPositions=new HashMap<>();
        for(int i=0;i<raw.faces().size();i++){
            var f=raw.faces().get(i);var group=faceGroup.get(i);
            require(f.ownerJoint().value().isPresent()&&f.ownerJoint().evidence().origin()==Evidence.Origin.AUTHORED,Status.PENDING,"unresolved face ownership "+i);
            String owner=f.ownerJoint().value().orElseThrow();
            require(f.evidence().origin()!=Evidence.Origin.UNKNOWN,Status.PENDING,"unknown face geometry");
            area(raw.vertices(),f.indices()); // Reject unsupported loops even if no splitting.
            for(int j:f.indices()){
                owners.get(j).add(owner);
                if(group!=null){
                    Group prev=assigned.putIfAbsent(j,group);
                    require(prev==null||prev==group,Status.PENDING,"vertex shared by segment groups");
                    var prior=witnessedPositions.putIfAbsent(positionKey(vertices.get(j).position()),group);
                    require(prior==null||prior==group,Status.PENDING,"coincident vertices in distinct segment groups");
                }
            }
        }
        int affected=0;
        for(int i=0;i<vertices.size();i++){
            var v=vertices.get(i);var skin=v.skin();
            require(!owners.get(i).isEmpty(),Status.PENDING,"unowned loose vertex");
            require(v.evidence().origin()!=Evidence.Origin.UNKNOWN,Status.PENDING,"unknown vertex geometry");
            if(v.normal().value().isPresent())require(v.normal().value().orElseThrow().length()>0,Status.REJECTED,"zero normal");
            require(skin.evidence().origin()!=Evidence.Origin.UNKNOWN,Status.PENDING,"unknown skin provenance");
            if(skin.kind()==Mesh.Skin.Kind.UNSKINNED){
                require(owners.get(i).size()==1,Status.PENDING,"ambiguous unskinned vertex ownership");
                skin=rigid(owners.get(i).iterator().next());
            }
            require(skin.kind()==Mesh.Skin.Kind.RIGID||skin.kind()==Mesh.Skin.Kind.WEIGHTED,Status.PENDING,"unknown weights");
            if(skin.kind()==Mesh.Skin.Kind.RIGID)
                require(owners.get(i).equals(Set.of(skin.influences().get(0).jointId())),Status.PENDING,"rigid ownership conflicts");
            Group g=assigned.get(i);
            if(g!=null){
                require(skin.kind()==Mesh.Skin.Kind.RIGID&&skin.influences().get(0).jointId().equals(g.owner()),Status.PENDING,"authored multiweight witness requires separate plan");
                Mesh.Skin next=g.skin(v.position());
                if(!next.influences().equals(skin.influences())){skin=next;affected++;}
            }else{
                Group other=witnessedPositions.get(positionKey(v.position()));
                require(other==null||!owners.get(i).contains(other.owner())||other.skin(v.position()).influences().equals(skin.influences()),
                        Status.PENDING,"coincident owner seam crosses witness boundary");
            }
            if(skin!=v.skin())vertices.set(i,withSkin(v,skin));
        }
        for(int i=0;i<raw.faces().size();i++)if(faceGroup.get(i)==null)
            for(int j:raw.faces().get(i).indices())require(!assigned.containsKey(j)||vertices.get(j).skin().influences().equals(raw.vertices().get(j).skin().influences()),
                    Status.PENDING,"shared vertex crosses witness boundary");
        List<Mesh.Face> faces=new ArrayList<>();List<Integer> origins=new ArrayList<>();List<EdgeOrigin> lineage=new ArrayList<>();
        Map<Group,Map<Cut,Integer>> caches=new IdentityHashMap<>();
        int split=0;double areaError=0;
        long outCorners=0;
        for(int i=0;i<raw.faces().size();i++){
            var f=raw.faces().get(i);Group g=faceGroup.get(i);List<List<Integer>> pieces=new ArrayList<>();pieces.add(f.indices());
            if(g!=null){
                var cache=caches.computeIfAbsent(g,k->new HashMap<>());
                List<Double> planes=g.planes();
                for(int k=0;k<planes.size();k++){
                    double plane=planes.get(k);List<List<Integer>> next=new ArrayList<>();
                    for(var piece:pieces)split(piece,g,plane,k,vertices,lineage,cache,next);
                    pieces=next;
                }
            }
            if(pieces.size()>1)split++;
            Vec3 originalArea=area(raw.vertices(),f.indices()),sum=Vec3.ZERO;
            for(var piece:pieces){
                Vec3 pa=area(vertices,piece);
                require(pa.dot(originalArea)>0,Status.REJECTED,"split winding changed");
                sum=sum.add(pa);
                require(faces.size()<MAX_FACES&&(outCorners+=piece.size())<=MAX_CORNERS,Status.BUDGET,"output mesh budget");
                faces.add(piece==f.indices()?f:new Mesh.Face(piece,f.ownerJoint(),f.material(),f.textureLayer(),f.evidence()));origins.add(i);
            }
            double error=sum.subtract(originalArea).length();
            require(error<=EPS*originalArea.length(),Status.REJECTED,"split area changed");
            areaError=Math.max(areaError,error);
        }
        Mesh mesh=new Mesh(rig,vertices,faces,raw.evidence());
        var bind=CpuSkinner.deform(mesh,Pose.bind(rig));double normalError=0;
        int maxInfluences=0;
        for(int i=0;i<vertices.size();i++){
            var v=vertices.get(i);var b=bind.vertices().get(i);
            require(near(v.position(),b.position()),Status.REJECTED,"bind position drift");
            if(v.normal().value().isPresent()){
                double error=v.normal().value().orElseThrow().subtract(b.normal().value().orElseThrow()).length();
                require(near(v.normal().value().orElseThrow(),b.normal().value().orElseThrow()),Status.REJECTED,"bind normal drift");
                normalError=Math.max(normalError,error);
            }
            maxInfluences=Math.max(maxInfluences,v.skin().influences().size());
        }
        return new Result(Status.SUCCESS,Optional.of(mesh),Optional.of(new Metrics(raw.vertices().size(),vertices.size(),raw.faces().size(),faces.size(),split,affected,maxInfluences,bind.maxRawWeightError(),bind.maxDisplacement(),normalError,areaError)),
                origins,lineage,fingerprint,SnapshotFingerprint.rigOf(rig),"finite bind/geometry verification only");
    }
    private static Vec3 positionKey(Vec3 p){return new Vec3(p.x()==0?0:p.x(),p.y()==0?0:p.y(),p.z()==0?0:p.z());}
    private static Mesh.Vertex withSkin(Mesh.Vertex v,Mesh.Skin skin){return new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),skin,v.evidence());}
    // Convex planar simple polygon, strictly nonzero edges. Collinear boundary corners
    // are permitted, but repeated points, backtracking or unsupported loops are not.
    private static Vec3 area(List<Mesh.Vertex> vs,List<Integer> face){
        require(face.size()<=256,Status.BUDGET,"polygon corner budget");
        var p=face.stream().map(i->vs.get(i).position()).toList();Vec3 o=p.get(0),a=Vec3.ZERO;
        require(new HashSet<>(p.stream().map(MeshSkinner::positionKey).toList()).size()==p.size(),Status.REJECTED,"repeated face position");
        double scale=0;for(Vec3 v:p)scale=Math.max(scale,v.subtract(o).length());
        require(scale>0,Status.REJECTED,"zero face extent");
        for(int i=1;i+1<p.size();i++)a=a.add(p.get(i).subtract(o).cross(p.get(i+1).subtract(o)).scale(.5));
        require(a.length()>EPS*scale*scale,Status.REJECTED,"degenerate face");
        Vec3 n=a.normalized();
        for(int i=0;i<p.size();i++){
            Vec3 v=p.get(i),w=p.get((i+1)%p.size()),edge=w.subtract(v);
            require(edge.length()>EPS*scale&&Math.abs(n.dot(v.subtract(o)))<=EPS*scale,Status.PENDING,"short edge/nonplanar face");
            for(Vec3 q:p)require(n.dot(edge.cross(q.subtract(v)))>=-EPS*scale*scale,Status.PENDING,"nonconvex or crossed face");
        }
        return a;
    }
    private static void split(List<Integer> piece,Group g,double plane,int planeIndex,List<Mesh.Vertex> vs,
                              List<EdgeOrigin> lineage,Map<Cut,Integer> cache,List<List<Integer>> out){
        boolean low=false,high=false;
        for(int i:piece){double d=g.project(vs.get(i).position())-plane;low|=d< -EPS;high|=d>EPS;}
        if(!low||!high){out.add(piece);return;}
        List<Integer> left=new ArrayList<>(),right=new ArrayList<>();
        for(int j=0;j<piece.size();j++){
            int a=piece.get(j),b=piece.get((j+1)%piece.size());
            double x=g.project(vs.get(a).position())-plane,y=g.project(vs.get(b).position())-plane;
            if(x<=EPS)left.add(a);if(x>=-EPS)right.add(a);
            if(x< -EPS&&y>EPS||x>EPS&&y< -EPS){
                Cut key=new Cut(Math.min(a,b),Math.max(a,b),planeIndex);
                Integer index=cache.get(key);
                if(index==null){
                    // Canonical physical endpoint order keeps duplicate UV seams coincident.
                    if(compare(vs.get(a).position(),vs.get(b).position())>0){int tmp=a;a=b;b=tmp;double t=x;x=y;y=t;}
                    double t=x/(x-y);
                    require(t>0&&t<1&&vs.size()<MAX_VERTICES,Status.BUDGET,"edge intersection budget or invalid fraction");
                    Mesh.Vertex v=interpolate(vs.get(a),vs.get(b),t,g);
                    index=vs.size();vs.add(v);lineage.add(new EdgeOrigin(index,a,b,t));cache.put(key,index);
                }
                left.add(index);right.add(index);
            }
        }
        require(left.size()>=3&&right.size()>=3,Status.REJECTED,"invalid polygon split");
        out.add(List.copyOf(left));out.add(List.copyOf(right));
    }
    private static int compare(Vec3 a,Vec3 b){
        int c=Double.compare(a.x(),b.x());if(c==0)c=Double.compare(a.y(),b.y());if(c==0)c=Double.compare(a.z(),b.z());return c;
    }
    private static double lerp(double a,double b,double f){return Vec3.finite(a*(1-f)+b*f);}
    private static Vec3 lerp(Vec3 a,Vec3 b,double f){return a.scale(1-f).add(b.scale(f));}
    private static <T> Evidence.Observation<T> interpolation(Evidence.Observation<T> a,Evidence.Observation<T> b,
                                                             java.util.function.BiFunction<T,T,T> mix){
        if(a.state()==Evidence.Observation.State.PRESENT&&b.state()==a.state()){
            require(a.evidence().origin()!=Evidence.Origin.UNKNOWN&&b.evidence().origin()!=Evidence.Origin.UNKNOWN,Status.PENDING,"unproven edge attributes");
            return Evidence.Observation.present(mix.apply(a.value().orElseThrow(),b.value().orElseThrow()),GENERATED);
        }
        // Both unknown/absent can retain that exact state. Mixed states cannot be fabricated.
        require(a.state()==b.state(),Status.PENDING,"incompatible edge attribute observations");
        return a.state()==Evidence.Observation.State.ABSENT?Evidence.Observation.absent(GENERATED):Evidence.Observation.unknown(a.evidence());
    }
    private static Mesh.Vertex interpolate(Mesh.Vertex a,Mesh.Vertex b,double f,Group g){
        Vec3 p=lerp(a.position(),b.position(),f);
        var n=interpolation(a.normal(),b.normal(),(x,y)->lerp(x,y,f));
        var uv=interpolation(a.uvSets(),b.uvSets(),(x,y)->{
            require(x.size()==y.size(),Status.PENDING,"UV set count mismatch");
            List<Mesh.Uv> values=new ArrayList<>();for(int i=0;i<x.size();i++)values.add(new Mesh.Uv(lerp(x.get(i).u(),y.get(i).u(),f),lerp(x.get(i).v(),y.get(i).v(),f)));return List.copyOf(values);
        });
        var color=interpolation(a.color(),b.color(),(x,y)->new Mesh.Color(lerp(x.r(),y.r(),f),lerp(x.g(),y.g(),f),lerp(x.b(),y.b(),f),lerp(x.a(),y.a(),f)));
        return new Mesh.Vertex(p,n,uv,color,g.skin(p),GENERATED);
    }
}

