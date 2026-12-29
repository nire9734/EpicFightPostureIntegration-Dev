package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Opt-in, finite local branch experiment. Never produces a runtime binding or
 * a CommonActionPlanner result. The old terminal augmentation path is unchanged. */
public final class BranchRegionMotion {
    private BranchRegionMotion(){}
    private static final double EPS=1e-8;
    private static final long MAX_WORK=2_000_000;
    public record Role(String joint,String parent,int direct,int mixed,int subtree,double localDelta,String state){}
    public record Comparison(String configuration,int training,int holdout,double trainingPosition,double holdoutPosition,
                             double holdoutNormal,int normals,double holdoutArea,int triangles){}
    public record Result(List<Role> roles,List<Comparison> comparisons,int sourcePoints,int targetPoints,
                         int targetInterior,int unmatchedSource,int unmatchedTarget,int virtuals,int samples,
                         double bindPosition,double bindNormal,double targetPosition,double targetNormal,double outside,
                         double maxWeightError,double maxJointLengthChange,double maxAreaChange,
                         String state,String reason) {
        public Result {roles=List.copyOf(roles);comparisons=List.copyOf(comparisons);}
    }
    private static final class Report {
        List<Role> roles=new ArrayList<>();List<Comparison> comparisons=new ArrayList<>();
        int sp,tp,interior,us,ut,virtuals,samples;
        double bp,bn,p,n,out,w,length,area;
        Result result(String state,String reason){return new Result(roles,comparisons,sp,tp,interior,us,ut,virtuals,samples,bp,bn,p,n,out,w,length,area,state,reason);}
    }
    private static Set<String> subtree(Rig rig,String root){
        var out=new LinkedHashSet<String>();var q=new ArrayDeque<String>();q.add(root);
        while(!q.isEmpty()){String id=q.removeFirst();out.add(id);q.addAll(rig.children().get(id));}
        return out;
    }
    private static boolean owned(Mesh.Vertex v,Set<String> ids){
        return v.skin().influences().stream().anyMatch(w->w.weight()>0&&ids.contains(w.jointId()));
    }
    private static List<Integer> points(Mesh m,Set<String> ids){
        var out=new ArrayList<Integer>();for(int i=0;i<m.vertices().size();i++)if(owned(m.vertices().get(i),ids))out.add(i);return out;
    }
    private static double normalError(CpuSkinner.Vertex a,CpuSkinner.Vertex b){
        if(a.normal().value().isEmpty()||b.normal().value().isEmpty())return 0;
        return a.normal().value().orElseThrow().normalized().subtract(b.normal().value().orElseThrow().normalized()).length();
    }
    private static double triangle(CpuSkinner.Result s,int a,int b,int c){
        var p=s.vertices().get(a).position();
        return s.vertices().get(b).position().subtract(p).cross(s.vertices().get(c).position().subtract(p)).length()/2;
    }
    private static List<int[]> triangles(Mesh mesh,Set<Integer> indices){
        var out=new ArrayList<int[]>();
        for(var f:mesh.faces())if(indices.containsAll(f.indices()))
            for(int k=1;k+1<f.indices().size();k++)out.add(new int[]{f.indices().get(0),f.indices().get(k),f.indices().get(k+1)});
        return out;
    }
    /** Compare authored source weights collapsed onto retained ancestors. No
     * fitting on the holdout, and no claim that a failed collapse disproves all
     * possible weights (the independent two-carrier feasibility test remains). */
    private static Comparison compare(Mesh mesh,List<SegmentMotion.Sample> samples,List<CpuSkinner.Result> ref,
                                      List<Integer> ids,Set<String> region,Set<String> kept,String name){
        var vs=new ArrayList<>(mesh.vertices());
        for(int i:ids){
            var v=vs.get(i);var weights=new TreeMap<String,Double>();
            for(var inf:v.skin().influences()){
                String j=inf.jointId();
                while(region.contains(j)&&!kept.contains(j))j=mesh.rig().byId().get(j).parentId().orElseThrow();
                weights.merge(j,inf.weight(),Double::sum);
            }
            var skin=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,weights.entrySet().stream().map(e->new Mesh.Influence(e.getKey(),e.getValue())).toList(),v.skin().evidence());
            vs.set(i,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),skin,v.evidence()));
        }
        var m=new Mesh(mesh.rig(),vs,mesh.faces(),mesh.evidence());
        var tris=triangles(m,new HashSet<>(ids));
        double train=0,hold=0,n=0,a=0;int normals=0;
        for(int k=0;k<samples.size();k++){
            var actual=ref.get(k);var reduced=CpuSkinner.deform(m,samples.get(k).pose());
            for(int i:ids){
                double e=actual.vertices().get(i).position().subtract(reduced.vertices().get(i).position()).length();
                if(k%2==0)train=Math.max(train,e);else{
                    hold=Math.max(hold,e);
                    if(actual.vertices().get(i).normal().value().isPresent()){normals++;n=Math.max(n,normalError(actual.vertices().get(i),reduced.vertices().get(i)));}
                }
            }
            if(k%2!=0)for(var t:tris)a=Math.max(a,Math.abs(triangle(actual,t[0],t[1],t[2])-triangle(reduced,t[0],t[1],t[2])));
        }
        return new Comparison(name,(samples.size()+1)/2,samples.size()/2,train,hold,n,normals,a,tris.size());
    }
    private static boolean properUnit(AffineTransform m){
        var x=m.columnX();var y=m.columnY();var z=m.columnZ();
        return Math.abs(x.length()-1)<=EPS&&Math.abs(y.length()-1)<=EPS&&Math.abs(z.length()-1)<=EPS&&
            Math.abs(x.dot(y))<=EPS&&Math.abs(x.dot(z))<=EPS&&Math.abs(y.dot(z))<=EPS&&Math.abs(x.cross(y).dot(z)-1)<=EPS;
    }
    private static boolean sameNormal(Mesh.Vertex a,Mesh.Vertex b){
        if(a.normal().value().isPresent()!=b.normal().value().isPresent())return false;
        return a.normal().value().isEmpty()||a.normal().value().orElseThrow().normalized().subtract(b.normal().value().orElseThrow().normalized()).length()<=EPS;
    }
    private static Map<String,Double> weights(Mesh.Vertex v){
        var r=new TreeMap<String,Double>();for(var w:v.skin().influences())if(w.weight()>0)r.put(w.jointId(),w.weight());return r;
    }
    public static Result inspect(SegmentGraph.Search search,SegmentGraph.Candidate candidate,RigMatch match,List<SegmentMotion.Sample> input){
        var r=new Report();
        try{
            var samples=List.copyOf(input);
            var sg=search.source();var tg=search.target();
            if(search.exhausted()||!search.candidates().contains(candidate)||!sg.complete()||!tg.complete()||
                !sg.fingerprint().equals(match.source())||!tg.fingerprint().equals(match.target())||
                !sg.fingerprint().equals(SnapshotFingerprint.of(sg.snapshot()))||!tg.fingerprint().equals(SnapshotFingerprint.of(tg.snapshot()))||
                candidate.source().chain().size()<2||candidate.target().chain().size()!=1||samples.size()<3||samples.size()>64)
                return r.result("PENDING","identity, graph or sample contract");
            var sm=sg.snapshot().mesh().value().orElseThrow();var tm=tg.snapshot().mesh().value().orElseThrow();
            var sr=sm.rig();var tr=tm.rig();String root=candidate.source().chain().get(0),owner=candidate.target().chain().get(0);
            var region=subtree(sr,root);var si=points(sm,region);var ti=points(tm,Set.of(owner));r.sp=si.size();r.tp=ti.size();
            long work=(long)samples.size()*((long)sm.vertices().size()*5+tm.vertices().size()*2+sr.joints().size()*region.size())+2L*si.size()*ti.size()+2L*si.size()*region.size()+
                (long)region.size()*tm.faces().size()*8;
            if(work>MAX_WORK||region.size()>32||si.isEmpty()||ti.isEmpty())return r.result("PENDING","branch work budget or absent support");
            double last=Double.NEGATIVE_INFINITY;
            for(var s:samples){if(s.pose().rig()!=sr||s.time()<=last)return r.result("PENDING","foreign pose or time");last=s.time();}
            // Roles describe observed support, local movement and hierarchy, not anatomy.
            var retained=new LinkedHashSet<>(candidate.source().chain());
            for(String j:sr.parentFirst())if(region.contains(j)){
                int d=0,m=0,sub=0;var descendants=subtree(sr,j);
                for(int i:si){var v=sm.vertices().get(i);if(owned(v,descendants))sub++;
                    if(owned(v,Set.of(j))){if(weights(v).size()==1)d++;else m++;}}
                double local=0;for(var s:samples)local=Math.max(local,SegmentMotion.residual(sr.byId().get(j).localBind(),s.pose().local().get(j)));
                String state=candidate.source().chain().contains(j)?"MAIN_PATH":
                    d+m>0?"OFF_PATH_SKIN_SUPPORT":sub>0?"OFF_PATH_INHERITED_SUPPORT":"NO_OBSERVED_SKIN_ROLE_UNKNOWN";
                r.roles.add(new Role(j,sr.byId().get(j).parentId().orElse(""),d,m,sub,local,state));
                if(sub>0)retained.add(j);
            }
            var ref=samples.stream().map(s->CpuSkinner.deform(sm,s.pose())).toList();
            r.comparisons.add(compare(sm,samples,ref,si,region,Set.of(root),"single-authored-collapse"));
            r.comparisons.add(compare(sm,samples,ref,si,region,new HashSet<>(candidate.source().chain()),"main-authored-collapse"));
            r.comparisons.add(compare(sm,samples,ref,si,region,retained,"skin-supported-tree-reference"));
            var term=TerminalGeometry.inspect(tg.snapshot(),owner);
            if(term.candidate().isPresent()){
                var v=term.candidate().orElseThrow();var dir=v.end().subtract(v.start());double denom=dir.dot(dir);
                r.interior=(int)ti.stream().map(i->tm.vertices().get(i).position()).distinct()
                    .filter(p->{double f=p.subtract(v.start()).dot(dir)/denom;return f>EPS&&f<1-EPS;}).count();
            }
            // Strict sufficient local correspondence: same normalized complete
            // surface points and normals with unambiguous authored weights.
            // This cannot certify arbitrary differing tessellation; refusal is
            // diagnostic, not evidence that the target cannot articulate.
            var sf=sg.frame().orElseThrow();var tf=tg.frame().orElseThrow();double scale=tf.diagonal()/sf.diagonal();
            var c=AffineTransform.fromColumns(new Vec3(scale,0,0),new Vec3(0,scale,0),new Vec3(0,0,scale),tf.center().subtract(sf.center().scale(scale)));
            var ci=c.inverse();double eps=EPS*Math.max(1,tf.diagonal());
            var map=new TreeMap<Integer,Integer>();var observed=new HashSet<Integer>();boolean ambiguous=false;
            for(int t:ti){
                var v=tm.vertices().get(t);var possible=new ArrayList<Integer>();
                for(int i:si)if(c.transformPoint(sm.vertices().get(i).position()).subtract(v.position()).length()<=eps&&sameNormal(sm.vertices().get(i),v))possible.add(i);
                if(possible.isEmpty()){r.ut++;continue;}
                observed.addAll(possible);
                var w=weights(sm.vertices().get(possible.get(0)));
                if(possible.stream().anyMatch(i->!weights(sm.vertices().get(i)).equals(w)))ambiguous=true;
                map.put(t,possible.get(0));
            }
            r.us=si.size()-observed.size();
            boolean proximal=match.mapping().stream().anyMatch(p->p.sourceId().equals(root)&&p.targetId().equals(owner));
            if(!proximal||candidate.state()==SegmentGraph.State.CONFLICT||candidate.state()==SegmentGraph.State.AMBIGUOUS||
                !term.independent()||r.us+r.ut>0||ambiguous)
                return r.result("PENDING","local branch gate: proximal="+proximal+" terminal="+term.independent()+" state="+candidate.state()+" unmatchedSource="+r.us+" unmatchedTarget="+r.ut+" ambiguousWeights="+ambiguous);
            if(sr.byId().get(root).parentId().isEmpty()||!tr.children().get(owner).isEmpty()||
                !properUnit(sr.modelBind().get(root))||!properUnit(tr.modelBind().get(owner))||
                si.stream().anyMatch(i->!region.containsAll(weights(sm.vertices().get(i)).keySet()))||
                ti.stream().anyMatch(i->!weights(tm.vertices().get(i)).equals(Map.of(owner,1.0)))||
                c.transformPoint(sr.modelBind().get(root).translation()).subtract(tr.modelBind().get(owner).translation()).length()>eps)
                return r.result("PENDING","mixed external support or proximal frame mismatch");
            // Use only the exact independent local witness. Preserve target
            // bind matrices and existing vertices, and clone source hierarchy
            // with measured similarity-conjugated bases (not arbitrary axes).
            var joints=new ArrayList<>(tr.joints());var globals=new LinkedHashMap<>(tr.modelBind());var binding=new LinkedHashMap<String,String>();binding.put(root,owner);
            var invScale=AffineTransform.fromColumns(new Vec3(1/scale,0,0),new Vec3(0,1/scale,0),new Vec3(0,0,1/scale),Vec3.ZERO);
            Evidence ev=new Evidence(Evidence.Origin.VIRTUAL,"efpi:local-branch","exact finite surface and confirmed proximal witness; diagnostic only");
            for(String j:sr.parentFirst())if(retained.contains(j)&&!j.equals(root)){
                String parent=binding.get(sr.byId().get(j).parentId().orElseThrow());
                if(parent==null)return r.result("PENDING","unresolved branch parent");
                if(sr.byId().get(j).evidence().origin()!=Evidence.Origin.AUTHORED||!properUnit(sr.modelBind().get(j)))return r.result("PENDING","unresolved virtual bind basis");
                String id="efpi:local-branch/"+j;
                if(globals.containsKey(id))return r.result("PENDING","virtual id collision");
                var global=c.multiply(sr.modelBind().get(j)).multiply(invScale);
                if(SegmentGeometry.witness(tg.snapshot(),owner,owner,global.translation()).filter(w->w.faces().equals(term.candidate().orElseThrow().faces())).isEmpty())
                    return r.result("PENDING","virtual pivot not backed by independent target solid");
                var local=globals.get(parent).inverse().multiply(global);
                joints.add(new Rig.Joint(id,"",Optional.of(parent),Rig.Role.JOINT,local,Evidence.Observation.present(local.translation(),ev),ev));
                globals.put(id,global);binding.put(j,id);
            }
            var rig=new Rig(joints);
            for(String j:tr.byId().keySet())if(SegmentMotion.residual(tr.modelBind().get(j),rig.modelBind().get(j))>EPS)return r.result("PENDING","original joint bind drift");
            var vertices=new ArrayList<>(tm.vertices());
            for(var entry:map.entrySet()){
                var v=vertices.get(entry.getKey());var inf=sm.vertices().get(entry.getValue()).skin().influences().stream()
                    .filter(x->x.weight()>0).map(x->new Mesh.Influence(binding.get(x.jointId()),x.weight())).toList();
                vertices.set(entry.getKey(),new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,inf,ev),v.evidence()));
            }
            var mesh=new Mesh(rig,vertices,tm.faces(),tm.evidence());
            var bind=CpuSkinner.deform(mesh,Pose.bind(rig));
            for(int i=0;i<vertices.size();i++){
                r.bp=Math.max(r.bp,bind.vertices().get(i).position().subtract(vertices.get(i).position()).length());
                if(vertices.get(i).normal().value().isPresent())r.bn=Math.max(r.bn,bind.vertices().get(i).normal().value().orElseThrow().normalized().subtract(vertices.get(i).normal().value().orElseThrow().normalized()).length());
            }
            if(r.bp>eps||r.bn>EPS)return r.result("PENDING","target bind mismatch");
            String sourceParent=sr.byId().get(root).parentId().orElseThrow();
            var tris=triangles(mesh,new HashSet<>(ti));
            for(int k=0;k<samples.size();k++){
                var pose=samples.get(k).pose();
                for(String j:binding.keySet())if(!properUnit(sr.byId().get(j).localBind().inverse().multiply(pose.local().get(j))))return r.result("PENDING","local dynamic affine not a verified rigid delta");
                // Remove ALL upstream motion, not only translation. Local
                // experiment does not resolve Root Motion/actor placement.
                var isolate=sr.modelBind().get(sourceParent).multiply(pose.model().get(sourceParent).inverse());
                var sourceModel=new LinkedHashMap<>(pose.model());
                for(String j:sr.parentFirst())sourceModel.put(j,isolate.multiply(sourceModel.get(j)));
                var isolated=CpuSkinner.deform(sm,Pose.fromModel(sr,sourceModel));
                var model=new LinkedHashMap<>(rig.modelBind());
                for(var e:binding.entrySet()){
                    var motion=isolate.multiply(pose.model().get(e.getKey())).multiply(sr.inverseModelBind().get(e.getKey()));
                    model.put(e.getValue(),c.multiply(motion).multiply(ci).multiply(rig.modelBind().get(e.getValue())));
                }
                var out=CpuSkinner.deform(mesh,Pose.fromModel(rig,model));r.w=Math.max(r.w,out.maxRawWeightError());
                for(int i=0;i<vertices.size();i++){
                    var p=out.vertices().get(i);
                    if(map.containsKey(i)){
                        var q=isolated.vertices().get(map.get(i));
                        r.p=Math.max(r.p,p.position().subtract(c.transformPoint(q.position())).length());
                        r.n=Math.max(r.n,normalError(p,q));
                    }else r.out=Math.max(r.out,p.position().subtract(bind.vertices().get(i).position()).length());
                }
                for(var e:binding.entrySet())if(!e.getKey().equals(root)){
                    String child=e.getValue(),parent=rig.byId().get(child).parentId().orElseThrow();
                    double d=model.get(child).translation().subtract(model.get(parent).translation()).length();
                    double d0=rig.modelBind().get(child).translation().subtract(rig.modelBind().get(parent).translation()).length();
                    r.length=Math.max(r.length,Math.abs(d-d0));
                }
                for(var t:tris)r.area=Math.max(r.area,Math.abs(triangle(out,t[0],t[1],t[2])-triangle(bind,t[0],t[1],t[2])));
            }
            // A finite source/target numeric equivalence witness, not a visual
            // or semantic pass. No successful partial configuration escapes.
            if(r.p>eps||r.n>EPS||r.out>eps||r.length>eps)return r.result("PENDING","local equivalence or outside isolation mismatch");
            r.virtuals=binding.size()-1;r.samples=samples.size();
            return r.result("LOCAL_REFERENCE_ONLY","exact local surface transfer; no full clip, root, provider, or admission contract");
        }catch(IllegalArgumentException|ArithmeticException e){return r.result("PENDING","local branch numeric/geometry refusal: "+e.getMessage());}
    }
}
