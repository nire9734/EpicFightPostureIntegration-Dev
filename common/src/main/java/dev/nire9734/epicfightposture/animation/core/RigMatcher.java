package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatch.*;

/** FOUNDATION.3 pure structural matching and four-component ranking. Never admits,
 * rejects, mutates, supplements or plays a rig. */
public final class RigMatcher {
    private static final int MAX_NODES=2048;
    private static final double ZERO=1e-10, SIDE=1e-8;
    private static final OptionalDouble NONE=OptionalDouble.empty();
    private static OptionalDouble val(double v){return OptionalDouble.of(Math.max(0,Math.min(1,v)));}
    private static boolean known(Evidence e){return e.origin()!=Evidence.Origin.UNKNOWN;}
    private static boolean frameKnown(ModelSnapshot s){return s.sourceFrame().value().isPresent()&&known(s.sourceFrame().evidence());}

    public static RigMatch compare(ModelSnapshot source,ModelSnapshot target) {
        Objects.requireNonNull(source);Objects.requireNonNull(target);
        SnapshotFingerprint sf=SnapshotFingerprint.of(source),tf=SnapshotFingerprint.of(target);
        View s=new View(source),t=new View(target);
        List<String> notes=new ArrayList<>();
        notes.add("structural component roots only; actual animation/root-motion contract not established");
        Scale scale=chooseScale(s,t);
        boolean exact=frameKnown(source)&&frameKnown(target)&&sf.rig().equals(tf.rig())&&s.allKnown()&&t.allKnown();
        Work work=new Work(s,t,scale,notes);
        if(s.count()>MAX_NODES||t.count()>MAX_NODES) {
            work.pendingAll("node budget exceeded");exact=false;
        } else if(!frameKnown(source)||!frameKnown(target)||s.managementConflict||t.managementConflict) {
            work.pendingAll("source frame or management-root ownership unresolved");exact=false;
        } else {
            try {
                work.prepare();
                if(exact)work.identity();
                else work.run();
            } catch(BranchAssignment.Exhausted e) {
                work.pendingAll("local assignment resource budget exceeded");
            } catch(IllegalArgumentException e) {
                work.pendingAll("normalized numeric data unavailable: "+e.getMessage());
            }
        }
        return work.result(sf,tf,exact);
    }

    private static Scale chooseScale(View s,View t) {
        if(!frameKnown(s.snapshot)||!frameKnown(t.snapshot))return new Scale(ScaleKind.UNKNOWN,NONE,NONE,"unknown coordinate frame");
        OptionalDouble a=s.meshDiagonal(),b=t.meshDiagonal();
        if(a.isPresent()&&b.isPresent())return new Scale(ScaleKind.MESH_AABB,a,b,"observed model geometry; no unsupported decoration exclusion");
        a=s.rigDiagonal();b=t.rigDiagonal();
        if(a.isPresent()&&b.isPresent())return new Scale(ScaleKind.RIG_AABB,a,b,"common skeleton fallback; mesh geometry unavailable/degenerate on either side");
        return new Scale(ScaleKind.UNKNOWN,a,b,"common scale unknown or degenerate");
    }
    private static final class Bounds {
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX;
        double maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
        void add(Vec3 v){minX=Math.min(minX,v.x());minY=Math.min(minY,v.y());minZ=Math.min(minZ,v.z());
            maxX=Math.max(maxX,v.x());maxY=Math.max(maxY,v.y());maxZ=Math.max(maxZ,v.z());}
        Optional<Vec3> extent(){
            if(!Double.isFinite(minX))return Optional.empty();
            try{return Optional.of(new Vec3(maxX-minX,maxY-minY,maxZ-minZ));}catch(IllegalArgumentException ex){return Optional.empty();}
        }
        OptionalDouble diagonal(){return extent().map(v->{try{double d=v.length();return d>ZERO?OptionalDouble.of(d):NONE;}catch(IllegalArgumentException ex){return NONE;}}).orElse(NONE);}
    }
    private static final class View {
        final ModelSnapshot snapshot;
        final Rig rig;
        final List<String> ids,roots;
        final Set<String> management=new HashSet<>(),owned=new HashSet<>();
        final Map<String,Bounds> shape=new HashMap<>();
        final Map<String,Integer> descendants=new HashMap<>();
        final Map<String,Vec3> normalized=new HashMap<>();
        final boolean ownershipComplete,managementConflict;
        View(ModelSnapshot snapshot) {
            this.snapshot=snapshot;rig=snapshot.rig();
            for(var j:rig.joints())if(j.role()==Rig.Role.MANAGEMENT_ROOT)management.add(j.id());
            ids=rig.byId().keySet().stream().filter(id->!management.contains(id)).sorted().toList();
            List<String> rr=new ArrayList<>();
            for(String root:rig.roots())if(management.contains(root))rr.addAll(rig.children().get(root));else rr.add(root);
            roots=rr.stream().sorted().toList();
            boolean complete=snapshot.mesh().value().isPresent()&&known(snapshot.mesh().evidence());
            if(snapshot.mesh().value().isPresent()) {
                Mesh mesh=snapshot.mesh().value().orElseThrow();
                for(Mesh.Face face:mesh.faces()){
                    if(face.ownerJoint().value().isEmpty()||!known(face.ownerJoint().evidence())){complete=false;continue;}
                    String id=face.ownerJoint().value().orElseThrow();owned.add(id);
                    Bounds b=shape.computeIfAbsent(id,k->new Bounds());
                    for(int index:face.indices()){
                        Mesh.Vertex v=mesh.vertices().get(index);
                        if(!known(v.evidence()))complete=false;else b.add(v.position());
                    }
                }
                for(Mesh.Vertex v:mesh.vertices()){
                    if(v.skin().kind()==Mesh.Skin.Kind.UNKNOWN||!known(v.skin().evidence()))complete=false;
                    for(Mesh.Influence i:v.skin().influences())if(i.weight()>0)owned.add(i.jointId());
                }
            }
            ownershipComplete=complete;
            managementConflict=management.stream().anyMatch(id->owned.contains(id)||!known(rig.byId().get(id).evidence()));
            List<String> reverse=new ArrayList<>(rig.parentFirst());Collections.reverse(reverse);
            for(String id:reverse){int n=0;for(String c:rig.children().get(id))n+=1+descendants.get(c);descendants.put(id,n);}
        }
        int count(){return ids.size();}
        boolean allKnown(){return ids.stream().allMatch(this::jointKnown);}
        boolean jointKnown(String id){
            Rig.Joint j=rig.byId().get(id);
            return known(j.evidence())&&(!roots.contains(id)||j.role()!=Rig.Role.UNKNOWN);
        }
        Vec3 point(String id){return rig.modelBind().get(id).translation();}
        OptionalDouble rigDiagonal(){
            if(!allKnown())return NONE;
            Bounds b=new Bounds();for(String id:ids)b.add(point(id));return b.diagonal();
        }
        OptionalDouble meshDiagonal(){
            if(snapshot.mesh().value().isEmpty()||!known(snapshot.mesh().evidence()))return NONE;
            Bounds b=new Bounds();
            for(Mesh.Vertex v:snapshot.mesh().value().orElseThrow().vertices()){
                if(!known(v.evidence()))return NONE;b.add(v.position());
            }
            return b.diagonal();
        }
        void prepare(OptionalDouble d){
            if(d.isEmpty()||roots.isEmpty())return;
            Vec3 origin=Vec3.ZERO;
            for(String root:roots)origin=origin.add(point(root).scale(1.0/roots.size()));
            for(String id:ids)if(jointKnown(id))normalized.put(id,point(id).subtract(origin).scale(1/d.getAsDouble()));
        }
        String parent(String id){return rig.byId().get(id).parentId().filter(p->!management.contains(p)).orElse(null);}
        List<String> children(String id){return rig.children().get(id);}
        boolean helper(String id,String parent){
            return ownershipComplete&&jointKnown(id)&&!owned.contains(id)&&children(id).size()==1
                    &&point(id).subtract(point(parent)).length()<=ZERO;
        }
        Optional<Vec3> geometry(String id,OptionalDouble d){
            if(!ownershipComplete||d.isEmpty()||!shape.containsKey(id))return Optional.empty();
            return shape.get(id).extent().map(v->v.scale(1/d.getAsDouble()));
        }
    }
    private record Branch(String id,List<String> skipped){}
    private record Group(List<Branch> source,List<Branch> target,String sp,String tp,boolean root){}
    private record Edge(double weight,List<String> evidence){}
    private record Features(boolean direction,boolean length,boolean shape){}
    private static final class Work {
        final View s,t;final Scale scale;final List<String> notes;
        final Map<String,Node> sn=new HashMap<>(),tn=new HashMap<>();
        final List<Pair> pairs=new ArrayList<>();
        final BranchAssignment.Budget budget=new BranchAssignment.Budget();
        final Deque<Group> queue=new ArrayDeque<>();
        Work(View s,View t,Scale scale,List<String> notes){
            this.s=s;this.t=t;this.scale=scale;this.notes=notes;
            for(String id:s.management)sn.put(id,new Node(id,State.MANAGEMENT_ROOT,List.of(),false,"explicit management root; excluded from coverage"));
            for(String id:t.management)tn.put(id,new Node(id,State.MANAGEMENT_ROOT,List.of(),false,"explicit management root; excluded from coverage"));
        }
        void prepare(){
            if(scale.kind()!=ScaleKind.UNKNOWN){s.prepare(scale.sourceDiagonal());t.prepare(scale.targetDiagonal());}
        }
        void pendingAll(String reason){notes.add(reason);
            for(String id:s.ids)sn.putIfAbsent(id,new Node(id,State.UNKNOWN,List.of(),true,reason));
            for(String id:t.ids)tn.putIfAbsent(id,new Node(id,State.UNKNOWN,List.of(),true,reason));
        }
        void identity(){
            for(String id:s.rig.parentFirst())if(!s.management.contains(id))
                pair(new Branch(id,List.of()),new Branch(id,List.of()),s.parent(id)==null,NONE,
                        List.of("equal complete rig fingerprint; original stable joint identity"));
        }
        void run(){
            queue.add(new Group(s.roots.stream().map(id->new Branch(id,List.of())).toList(),
                    t.roots.stream().map(id->new Branch(id,List.of())).toList(),null,null,true));
            while(!queue.isEmpty())group(queue.removeFirst());
        }
        void pair(Branch a,Branch b,boolean root,OptionalDouble weight,List<String> evidence){
            sn.put(a.id,new Node(a.id,State.MATCHED,List.of(b.id),false,"confirmed"));
            tn.put(b.id,new Node(b.id,State.MATCHED,List.of(a.id),false,"confirmed"));
            pairs.add(new Pair(a.id,b.id,root,a.skipped,b.skipped,weight,evidence));
        }
        List<Branch> branches(View v,String p,Map<String,Node> nodes,State side) {
            List<Branch> out=new ArrayList<>();
            for(String id:v.children(p)){
                List<String> skipped=new ArrayList<>();String parent=p;
                while(v.helper(id,parent)){
                    skipped.add(id);nodes.put(id,new Node(id,side,List.of(),true,"observed geometry-free zero-length helper bypass; clip use unverified"));
                    parent=id;id=v.children(id).get(0);
                }
                out.add(new Branch(id,List.copyOf(skipped)));
            }
            out.sort(Comparator.comparing(Branch::id));return out;
        }
        void subtree(View v,Map<String,Node> nodes,String id,State state,List<String> candidates,boolean unmatched,String reason){
            nodes.putIfAbsent(id,new Node(id,state,candidates,unmatched,reason));
            Deque<String> q=new ArrayDeque<>(v.children(id));
            while(!q.isEmpty()){String c=q.removeFirst();
                State child=state==State.AMBIGUOUS?State.UNKNOWN:state;
                if(!v.jointKnown(c))child=State.UNKNOWN;
                nodes.putIfAbsent(c,new Node(c,child,List.of(),true,"ancestor unresolved/unmapped: "+id));q.addAll(v.children(c));}
        }
        void group(Group g){
            List<Branch> a=g.source,b=g.target;
            if(a.stream().anyMatch(x->!s.jointKnown(x.id))||b.stream().anyMatch(x->!t.jointKnown(x.id))){
                for(Branch x:a)subtree(s,sn,x.id,State.UNKNOWN,List.of(),true,"unknown local branch evidence");
                for(Branch x:b)subtree(t,tn,x.id,State.UNKNOWN,List.of(),true,"unknown local branch evidence");return;
            }
            if(g.root&&a.size()==1&&b.size()==1){
                confirm(a.get(0),b.get(0),true,NONE,List.of("unique explicit structural component root on both sides"));return;
            }
            if(a.isEmpty()||b.isEmpty()){
                for(Branch x:a)subtree(s,sn,x.id,State.SOURCE_ONLY,List.of(),true,"no opposite local branches");
                for(Branch x:b)subtree(t,tn,x.id,State.TARGET_ONLY,List.of(),true,"no opposite local branches");return;
            }
            if(a.size()>BranchAssignment.MAX_WIDTH||b.size()>BranchAssignment.MAX_WIDTH)throw new BranchAssignment.Exhausted();
            Features features=features(g);
            double[][] w=new double[a.size()][b.size()];Edge[][] edges=new Edge[a.size()][b.size()];
            for(int i=0;i<a.size();i++)for(int j=0;j<b.size();j++){
                Edge e=edge(a.get(i).id,b.get(j).id,g,features);edges[i][j]=e;w[i][j]=e.weight;
            }
            BranchAssignment.Result assignment=BranchAssignment.solve(w,b.size(),budget);
            Map<Integer,List<String>> reverse=new HashMap<>();
            for(int i=0;i<a.size();i++)for(int j:assignment.rows().get(i).targets())
                reverse.computeIfAbsent(j,k->new ArrayList<>()).add(a.get(i).id);
            for(int i=0;i<a.size();i++){
                Branch x=a.get(i);var choices=assignment.rows().get(i);
                if(choices.targets().size()==1&&!choices.unmatched()){
                    int j=choices.targets().get(0);
                    if(reverse.get(j).size()!=1)throw new IllegalStateException("assignment uniqueness");
                    Edge e=edges[i][j];confirm(x,b.get(j),g.root,OptionalDouble.of(e.weight),e.evidence);
                }else if(choices.targets().isEmpty())subtree(s,sn,x.id,State.SOURCE_ONLY,List.of(),true,"no selected positive local edge");
                else subtree(s,sn,x.id,State.AMBIGUOUS,choices.targets().stream().map(j->b.get(j).id).toList(),choices.unmatched(),"multiple near-optimal assignments");
            }
            for(int j=0;j<b.size();j++){
                Branch x=b.get(j);if(tn.containsKey(x.id))continue;
                List<String> candidates=reverse.getOrDefault(j,List.of());
                if(candidates.isEmpty())subtree(t,tn,x.id,State.TARGET_ONLY,List.of(),true,"no selected positive local edge");
                else subtree(t,tn,x.id,State.AMBIGUOUS,candidates,assignment.targetUnmatched().get(j),"multiple near-optimal assignments");
            }
        }
        void confirm(Branch a,Branch b,boolean root,OptionalDouble weight,List<String> evidence){
            pair(a,b,root,weight,evidence);
            queue.addLast(new Group(branches(s,a.id,sn,State.SOURCE_ONLY),branches(t,b.id,tn,State.TARGET_ONLY),a.id,b.id,false));
        }
        Features features(Group g){
            boolean shape=scale.kind()!=ScaleKind.UNKNOWN
                    &&g.source.stream().allMatch(x->s.geometry(x.id,scale.sourceDiagonal()).isPresent())
                    &&g.target.stream().allMatch(x->t.geometry(x.id,scale.targetDiagonal()).isPresent());
            if(g.root)return new Features(false,false,shape);
            boolean direction=g.source.stream().allMatch(x->s.point(x.id).subtract(s.point(g.sp)).length()>ZERO)
                    &&g.target.stream().allMatch(x->t.point(x.id).subtract(t.point(g.tp)).length()>ZERO);
            boolean length=scale.kind()!=ScaleKind.UNKNOWN
                    &&(g.source.stream().allMatch(x->s.normalized.get(x.id).subtract(s.normalized.get(g.sp)).length()>ZERO)
                    ||g.target.stream().allMatch(x->t.normalized.get(x.id).subtract(t.normalized.get(g.tp)).length()>ZERO));
            return new Features(direction,length,shape);
        }
        Edge edge(String a,String b,Group g,Features features){
            List<Double> terms=new ArrayList<>();List<String> why=new ArrayList<>();
            Vec3 ap=s.normalized.get(a),bp=t.normalized.get(b);
            if(ap!=null&&bp!=null){
                if((ap.x()>SIDE&&bp.x()<-SIDE)||(ap.x()<-SIDE&&bp.x()>SIDE))
                    return new Edge(-1,List.of("opposite canonical lateral sides; unresolved rather than mirrored"));
                term(terms,why,"normalized position",close(ap,bp));
            }else why.add("normalized position unknown");
            term(terms,why,"child degree",similarCount(s.children(a).size(),t.children(b).size()));
            term(terms,why,"descendant count",similarCount(s.descendants.get(a),t.descendants.get(b)));
            if(!g.root){
                Vec3 av=s.point(a).subtract(s.point(g.sp)),bv=t.point(b).subtract(t.point(g.tp));
                if(features.direction)
                    term(terms,why,"segment direction",(1+Math.max(-1,Math.min(1,av.normalized().dot(bv.normalized()))))/2);
                else why.add("direction not common across local alternatives");
                if(features.length){
                    double al=ap.subtract(s.normalized.get(g.sp)).length(),bl=bp.subtract(t.normalized.get(g.tp)).length();
                    if(Math.max(al,bl)>ZERO)term(terms,why,"normalized segment length",similarCount(al,bl));
                    else why.add("both segment lengths zero");
                }else why.add("segment length not common across local alternatives");
            }
            Optional<Vec3> ash=s.geometry(a,scale.sourceDiagonal()),bsh=t.geometry(b,scale.targetDiagonal());
            if(features.shape){
                Vec3 x=ash.get(),y=bsh.get();
                term(terms,why,"owned geometry AABB extent",(similarCount(x.x(),y.x())+similarCount(x.y(),y.y())+similarCount(x.z(),y.z()))/3);
            }else why.add("owned geometry not common across local alternatives");
            String an=s.rig.byId().get(a).name(),bn=t.rig.byId().get(b).name();
            if(!an.isBlank()&&an.equals(bn))why.add("matching name hint (not a tie-break)");
            // Fixed initial neutral cost for an unmatched branch; not an action-admission cutoff.
            return new Edge(terms.stream().mapToDouble(Double::doubleValue).average().orElse(0)-.5,List.copyOf(why));
        }
        RigMatch result(SnapshotFingerprint sf,SnapshotFingerprint tf,boolean exact){
            for(String id:s.ids)sn.putIfAbsent(id,new Node(id,State.UNKNOWN,List.of(),true,"unvisited branch"));
            for(String id:t.ids)tn.putIfAbsent(id,new Node(id,State.UNKNOWN,List.of(),true,"unvisited branch"));
            List<Node> sl=sn.values().stream().sorted(Comparator.comparing(Node::id)).toList(),tl=tn.values().stream().sorted(Comparator.comparing(Node::id)).toList();
            boolean pending=sl.stream().anyMatch(Work::unresolved)||tl.stream().anyMatch(Work::unresolved);
            Map<String,String> map=new HashMap<>(),inverse=new HashMap<>();
            for(Pair p:pairs){
                if(map.put(p.sourceId(),p.targetId())!=null||inverse.put(p.targetId(),p.sourceId())!=null)
                    throw new IllegalStateException("non-unique mapping");
            }
            List<Double> hs=new ArrayList<>(),ps=new ArrayList<>(),rs=new ArrayList<>();
            boolean ancestryOK=true, numericOK=true;
            for(Pair p:pairs){
                String a=p.sourceId(),b=p.targetId(),pa=s.parent(a),pb=t.parent(b);
                String ma=nearest(s,pa,map.keySet()),mb=nearest(t,pb,inverse.keySet());
                boolean ancestor=Objects.equals(ma==null?null:map.get(ma),mb);
                if(!ancestor)ancestryOK=false;
                boolean immediate=pa==null?pb==null:map.containsKey(pa)&&Objects.equals(map.get(pa),pb);
                hs.add(((immediate?1:0)+(ancestor?1:0)+similarCount(s.children(a).size(),t.children(b).size()))/3);
                if(s.normalized.containsKey(a)&&t.normalized.containsKey(b)){
                    try {
                    ps.add(close(s.normalized.get(a),t.normalized.get(b)));
                    if(ancestor&&ma!=null&&mb!=null){
                        double x=s.normalized.get(a).subtract(s.normalized.get(ma)).length(),
                               y=t.normalized.get(b).subtract(t.normalized.get(mb)).length();
                        if(Math.max(x,y)>ZERO)rs.add(similarCount(x,y));
                    }
                    } catch(IllegalArgumentException ex){numericOK=false;}
                }
            }
            if(!numericOK){notes.add("numeric score sample unavailable");pending=true;ps.clear();rs.clear();}
            if(!ancestryOK){notes.add("global ancestor consistency not established");pending=true;}
            Component h=component(hs,pairs.size(),"mean of immediate parent, nearest mapped ancestor, child-degree ratio");
            Component p=component(ps,pairs.size(),"mean 1/(1+distance) after common scale and root-origin normalization");
            int segments=(int)pairs.stream().filter(x->!x.root()).count();
            Component r=component(rs,segments,"nearest mapped ancestor segment min/max; both-zero excluded");
            int n=s.count()+t.count(),m=pairs.size()*2;
            Component c=new Component(n==0?NONE:OptionalDouble.of((double)m/n),m,n,
                    pending?"confirmed coverage lower bound; unresolved correspondence excluded":"2*confirmed pairs / all non-management nodes");
            OptionalDouble total=NONE;
            if(!pending&&h.value().isPresent()&&p.value().isPresent()&&r.value().isPresent()&&c.value().isPresent())
                total=OptionalDouble.of((h.value().getAsDouble()+p.value().getAsDouble()+r.value().getAsDouble()+c.value().getAsDouble())/4);
            if(total.isEmpty())notes.add("total unavailable: missing comparable component or unresolved correspondence");
            return new RigMatch(sf,tf,exact,scale,sl,tl,pairs,h,p,r,c,total,notes);
        }
        static boolean unresolved(Node n){return n.state()==State.UNKNOWN||n.state()==State.AMBIGUOUS;}
    }
    private static String nearest(View v,String id,Set<String> matched){while(id!=null&&!matched.contains(id))id=v.parent(id);return id;}
    private static Component component(List<Double> values,int possible,String reason){
        return new Component(values.isEmpty()?NONE:val(values.stream().mapToDouble(Double::doubleValue).average().orElseThrow()),values.size(),possible,reason);
    }
    private static double similarCount(double a,double b){return Math.max(a,b)==0?1:Math.min(a,b)/Math.max(a,b);}
    private static double close(Vec3 a,Vec3 b){return 1/(1+a.subtract(b).length());}
    private static void term(List<Double> values,List<String> reasons,String name,double value){values.add(value);reasons.add(name+"="+value);}
    private RigMatcher(){}
}
