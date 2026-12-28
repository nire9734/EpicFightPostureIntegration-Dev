package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Diagnostic F3 graph of observed skin support, not an anatomical label or an
 * admission certificate. Surface area quadrature distributes each triangle's
 * area to its corners; weights split that mass between influencing joints.
 * Unknown support is explicit and is never guessed from a joint name. */
public final class SegmentGraph {
    private SegmentGraph() {}
    public enum State { CONFIRMED_GEOMETRY, INFERRED, AMBIGUOUS, CONFLICT, UNKNOWN }
    public record Budget(int joints,int vertices,int corners,int groups,int comparisons) {
        public Budget { if(joints<1||vertices<1||corners<1||groups<1||comparisons<1)throw new IllegalArgumentException("invalid budget"); }
        public static Budget diagnostic(){return new Budget(128,20000,100000,384,30000);}
    }
    public record Frame(Vec3 center,double diagonal) {
        Vec3 normalize(Vec3 p){return p.subtract(center).scale(1/diagonal);}
    }
    public record Region(List<String> chain,List<String> externalChildren,List<Integer> vertices,Vec3 center,Vec3 extent,
                         double areaMass,double mixedMass,int fullySupported) {
        public Region {chain=List.copyOf(chain);externalChildren=List.copyOf(externalChildren);vertices=List.copyOf(vertices);}
    }
    public record Graph(ModelSnapshot snapshot,SnapshotFingerprint fingerprint,Optional<Frame> frame,
                        List<Region> regions,int unsupportedJoints,double unknownArea,double inferredRigidArea,boolean complete,String reason) {
        public Graph {regions=List.copyOf(regions);}
    }
    public record Candidate(Region source,Region target,double cost,State state,String reason) {}
    public record Search(Graph source,Graph target,List<Candidate> candidates,int comparisons,boolean exhausted,
                         List<Candidate> proposal,int proposalStates,boolean proposalExhausted,String reason) {
        public Search {candidates=List.copyOf(candidates);proposal=List.copyOf(proposal);}
    }
    private static final double EPS=1e-8;
    private static boolean known(Evidence e){return e.origin()==Evidence.Origin.AUTHORED;}
    private static final class Bounds {
        Vec3 lo,hi;
        void add(Vec3 p){lo=lo==null?p:new Vec3(Math.min(lo.x(),p.x()),Math.min(lo.y(),p.y()),Math.min(lo.z(),p.z()));
            hi=hi==null?p:new Vec3(Math.max(hi.x(),p.x()),Math.max(hi.y(),p.y()),Math.max(hi.z(),p.z()));}
        Vec3 extent(){return hi.subtract(lo);}
        Vec3 center(){return lo.add(hi).scale(.5);}
    }
    private static Graph pending(ModelSnapshot s,String why){return new Graph(s,SnapshotFingerprint.of(s),Optional.empty(),List.of(),s.rig().joints().size(),0,0,false,why);}
    public static Graph extract(ModelSnapshot s,Budget b){
        Objects.requireNonNull(s);Objects.requireNonNull(b);
        var mesh=s.mesh().value().orElse(null);
        if(mesh==null||!known(s.mesh().evidence())||!known(mesh.evidence())||s.sourceFrame().value().isEmpty()||!known(s.sourceFrame().evidence()))return pending(s,"unobserved mesh or canonical frame");
        if(s.rig().joints().size()>b.joints||mesh.vertices().size()>b.vertices)return pending(s,"graph input budget");
        long corners=0;for(var f:mesh.faces())if((corners+=f.indices().size())>b.corners)return pending(s,"corner budget");
        long influences=0;for(var v:mesh.vertices())if((influences+=v.skin().influences().size())>b.corners)return pending(s,"influence budget");
        try{
            var area=new double[mesh.vertices().size()];double unknown=0,inferred=0;
            var owners=new String[area.length];var ownerConflict=new boolean[area.length];
            for(var f:mesh.faces()){
                String owner=known(f.evidence())&&known(f.ownerJoint().evidence())?f.ownerJoint().value().orElse(null):null;
                for(int i:f.indices()){
                    if(owner==null||owners[i]!=null&&!owners[i].equals(owner))ownerConflict[i]=true;
                    else owners[i]=owner;
                }
                int a=f.indices().get(0);
                for(int k=1;k+1<f.indices().size();k++){
                    int c=f.indices().get(k),d=f.indices().get(k+1);
                    double ar=mesh.vertices().get(c).position().subtract(mesh.vertices().get(a).position()).cross(mesh.vertices().get(d).position().subtract(mesh.vertices().get(a).position())).length()/2;
                    if(!known(f.evidence())){unknown+=ar;continue;}
                    for(int i:new int[]{a,c,d})area[i]+=ar/3;
                }
            }
            var bounds=new Bounds();var support=new TreeMap<String,Map<Integer,Double>>();
            for(int i=0;i<area.length;i++)if(area[i]>0){
                var v=mesh.vertices().get(i);bounds.add(v.position());
                boolean inferredRigid=v.skin().evidence().origin()==Evidence.Origin.INFERRED&&v.skin().kind()==Mesh.Skin.Kind.RIGID
                    &&!ownerConflict[i]&&Objects.equals(owners[i],v.skin().influences().get(0).jointId());
                if(!known(v.evidence())||(!known(v.skin().evidence())&&!inferredRigid)||v.skin().influences().isEmpty()){unknown+=area[i];continue;}
                if(inferredRigid)inferred+=area[i];
                double sum=v.skin().influences().stream().mapToDouble(Mesh.Influence::weight).sum();
                for(var w:v.skin().influences())if(w.weight()>0){
                    var j=s.rig().byId().get(w.jointId());
                    if(j.role()==Rig.Role.MANAGEMENT_ROOT||!known(j.evidence())){unknown+=area[i]*w.weight()/sum;continue;}
                    support.computeIfAbsent(w.jointId(),x->new TreeMap<>()).put(i,w.weight()/sum);
                }
            }
            if(bounds.lo==null||bounds.extent().length()<=EPS)return pending(s,"empty surface");
            var frame=new Frame(bounds.center(),bounds.extent().length());
            var regions=new ArrayList<Region>();
            // A contiguous path may include an unsupported intermediary. A branch
            // not on the path is explicitly retained, never silently made passive.
            for(String leaf:support.keySet()){
                List<String> chain=new ArrayList<>();String id=leaf;int n=0;
                while(id!=null&&n++<4){
                    chain.add(0,id);
                    if(support.containsKey(id)){
                        if(regions.size()>=b.groups)return pending(s,"chain group budget");
                        var combined=new TreeMap<Integer,Double>();
                        for(String joint:chain)for(var e:support.getOrDefault(joint,Map.of()).entrySet())combined.merge(e.getKey(),e.getValue(),Double::sum);
                        var rb=new Bounds();Vec3 center=Vec3.ZERO;double mass=0,mixed=0;int full=0;
                        for(var e:combined.entrySet()){
                            int i=e.getKey();double weight=e.getValue(),m=area[i]*weight;Vec3 p=mesh.vertices().get(i).position();
                            rb.add(p);mass+=m;center=center.add(p.scale(m));
                            if(weight>=1-1e-6)full++;else mixed+=m;
                        }
                        var external=new TreeSet<String>();
                        for(String node:chain)for(String child:s.rig().children().get(node))if(!chain.contains(child))external.add(child);
                        if(mass>0)regions.add(new Region(chain,new ArrayList<>(external),new ArrayList<>(combined.keySet()),center.scale(1/mass),rb.extent(),mass,mixed,full));
                    }
                    String parent=s.rig().byId().get(id).parentId().orElse(null);
                    if(parent!=null&&(s.rig().byId().get(parent).role()==Rig.Role.MANAGEMENT_ROOT))break;
                    id=parent;
                }
            }
            return new Graph(s,SnapshotFingerprint.of(s),Optional.of(frame),regions,s.rig().joints().size()-support.size(),unknown,inferred,unknown==0,"authored weights or corroborated rigid part inference; visibility and semantic role unverified");
        }catch(IllegalArgumentException|ArithmeticException ex){return pending(s,"nonfinite geometry: "+ex.getMessage());}
    }
    /** Geometry relationships are pair evidence, never a deletion/merging rule.
     * Bounds containment is deliberately distinguished from solid containment;
     * the snapshot has no proof of visibility or renderer-side copy transforms. */
    public enum RelationKind { NESTED_COINCIDENT, OVERLAP, CONNECTED, DISJOINT, UNKNOWN }
    public record Relationship(String first,String second,RelationKind kind,boolean sharedWeights,
                               boolean inherited,boolean sameBindFrame,int commonPoints,String reason) {}
    public record Relations(List<Relationship> pairs,boolean exhausted) {
        public Relations {pairs=List.copyOf(pairs);}
        boolean competing(String a,String b){
            return pairs.stream().anyMatch(p->p.kind==RelationKind.NESTED_COINCIDENT&&
                (p.first.equals(a)&&p.second.equals(b)||p.first.equals(b)&&p.second.equals(a)));
        }
    }
    private static boolean contains(Bounds a,Bounds b){
        return a.lo.x()<=b.lo.x()+EPS&&a.lo.y()<=b.lo.y()+EPS&&a.lo.z()<=b.lo.z()+EPS
            &&a.hi.x()>=b.hi.x()-EPS&&a.hi.y()>=b.hi.y()-EPS&&a.hi.z()>=b.hi.z()-EPS;
    }
    private static boolean intersects(Bounds a,Bounds b){
        return a.lo.x()<=b.hi.x()+EPS&&b.lo.x()<=a.hi.x()+EPS
            &&a.lo.y()<=b.hi.y()+EPS&&b.lo.y()<=a.hi.y()+EPS
            &&a.lo.z()<=b.hi.z()+EPS&&b.lo.z()<=a.hi.z()+EPS;
    }
    public static Relations relationships(Graph g){
        if(g.frame.isEmpty())return new Relations(List.of(),true);
        if(!g.complete)return new Relations(List.of(),false);
        var mesh=g.snapshot.mesh().value().orElseThrow();
        var rig=g.snapshot.rig();
        var single=g.regions.stream().filter(r->r.chain.size()==1).toList();
        if(single.size()>128)return new Relations(List.of(),true);
        var boxes=new ArrayList<Bounds>();var points=new ArrayList<Set<Vec3>>();var indices=new ArrayList<Set<Integer>>();
        for(var r:single){
            var box=new Bounds();var ps=new HashSet<Vec3>();
            for(int i:r.vertices){Vec3 v=mesh.vertices().get(i).position();box.add(v);ps.add(v);}
            boxes.add(box);points.add(ps);indices.add(new HashSet<>(r.vertices));
        }
        long work=0;var out=new ArrayList<Relationship>();
        for(int i=0;i<single.size();i++)for(int j=i+1;j<single.size();j++){
            String a=single.get(i).chain.get(0),b=single.get(j).chain.get(0);
            work+=points.get(i).size()+indices.get(i).size();
            if(work>2_000_000)return new Relations(List.of(),true);
            var x=boxes.get(i);var y=boxes.get(j);
            boolean same=SegmentMotion.residual(rig.modelBind().get(a),rig.modelBind().get(b))<=EPS;
            boolean inherited=Proposal.ancestor(rig,a,b)||Proposal.ancestor(rig,b,a);
            boolean shared=indices.get(i).stream().anyMatch(indices.get(j)::contains);
            int common=(int)points.get(i).stream().filter(points.get(j)::contains).count();
            RelationKind kind=same&&(contains(x,y)||contains(y,x))?RelationKind.NESTED_COINCIDENT
                :shared||intersects(x,y)&&common==0?RelationKind.OVERLAP
                :common>0?RelationKind.CONNECTED:RelationKind.DISJOINT;
            out.add(new Relationship(a,b,kind,shared,inherited,same,common,
                "bounds/points and skin support only; visibility, renderer inheritance and independent motion unresolved"));
        }
        return new Relations(out,false);
    }
    /** Fully supported corner samples gained by combining a path, beyond
     * independently fully supported samples of each joint. No weight discarded. */
    public static int recoveredVertices(Graph graph,Region region){
        if(region.chain.size()<2)return 0;
        int individual=graph.regions.stream().filter(r->r.chain.size()==1&&region.chain.contains(r.chain.get(0)))
            .mapToInt(Region::fullySupported).sum();
        return Math.max(0,region.fullySupported-individual);
    }
    private static double pivotCost(Graph a,Region x,Graph b,Region y){
        var ap=a.snapshot.rig().modelBind().get(x.chain.get(0)).translation();
        var bp=b.snapshot.rig().modelBind().get(y.chain.get(0)).translation();
        var ax=ap.subtract(x.center).scale(1/a.frame.orElseThrow().diagonal);
        var by=bp.subtract(y.center).scale(1/b.frame.orElseThrow().diagonal);
        // An additional ordering hypothesis, not a semantic cutoff.
        return ax.subtract(by).length();
    }
    private static double cost(Graph a,Region x,Graph b,Region y){
        var af=a.frame.orElseThrow();var bf=b.frame.orElseThrow();
        return af.normalize(x.center).subtract(bf.normalize(y.center)).length()
            +x.extent.scale(1/af.diagonal).subtract(y.extent.scale(1/bf.diagonal)).length()
            +Math.abs(x.areaMass/(af.diagonal*af.diagonal)-y.areaMass/(bf.diagonal*bf.diagonal));
    }
    private static boolean sameSupport(Graph a,Region x,Graph b,Region y){
        // Strict numerical identity of the entire normalized point set, independent
        // of corner/triangle multiplicity. Never a tolerance for visual quality.
        if(!a.complete||!b.complete||x.fullySupported!=x.vertices.size()||y.fullySupported!=y.vertices.size()
                ||x.vertices.size()>128||y.vertices.size()>128||x.vertices.size()<3||y.vertices.size()<3)return false;
        var av=normalized(a,x);var bv=normalized(b,y);
        if(av.size()<3||bv.size()<3)return false;
        Vec3 p=av.get(0),q=av.get(1);
        if(av.stream().noneMatch(v->q.subtract(p).cross(v.subtract(p)).length()>EPS))return false;
        return av.stream().allMatch(v->bv.stream().anyMatch(w->v.subtract(w).length()<=EPS))
            &&bv.stream().allMatch(v->av.stream().anyMatch(w->v.subtract(w).length()<=EPS));
    }
    private static List<Vec3> normalized(Graph g,Region r){
        var mesh=g.snapshot.mesh().value().orElseThrow();
        return r.vertices.stream().map(i->g.frame.orElseThrow().normalize(mesh.vertices().get(i).position())).distinct().toList();
    }
    public static Search compare(Graph a,Graph b,Budget budget){return compare(a,b,budget,true);}
    /** Baseline solely for finite diagnostic comparison. */
    public static Search compareLegacy(Graph a,Graph b,Budget budget){return compare(a,b,budget,false);}
    private static Search compare(Graph a,Graph b,Budget budget,boolean relational){
        if(a.frame.isEmpty()||b.frame.isEmpty())return new Search(a,b,List.of(),0,true,List.of(),0,true,"graph unavailable");
        if(a.snapshot.generation()!=b.snapshot.generation())return new Search(a,b,List.of(),0,true,List.of(),0,true,"generation mismatch");
        long count=(long)a.regions.size()*b.regions.stream().filter(r->r.chain.size()==1).count();
        if(count>budget.comparisons)return new Search(a,b,List.of(),0,true,List.of(),0,true,"comparison budget");
        var relations=relational?relationships(b):new Relations(List.of(),false);
        if(relations.exhausted)return new Search(a,b,List.of(),0,true,List.of(),0,true,"relation evidence unavailable or budget");
        var gains=new HashMap<List<String>,Integer>();
        if(relational)for(var region:a.regions)gains.put(region.chain,recoveredVertices(a,region));
        var result=new ArrayList<Candidate>();int checks=0;long pointChecks=0;
        for(var y:b.regions)if(y.chain.size()==1){
            var row=new ArrayList<Candidate>();
            for(var x:a.regions){
                checks++;double c=cost(a,x,b,y);
                boolean exact=false;
                if(c<=EPS&&x.vertices.size()<=128&&y.vertices.size()<=128){
                    pointChecks+=2L*x.vertices.size()*y.vertices.size();
                    if(pointChecks>2_000_000)return new Search(a,b,List.of(),checks,true,List.of(),0,true,"point comparison budget");
                    exact=sameSupport(a,x,b,y);
                }
                row.add(new Candidate(x,y,c,exact?State.CONFIRMED_GEOMETRY:State.INFERRED,"area-weighted support location/extent/mass; no role proof"));
            }
            row.sort(Comparator.comparingDouble(Candidate::cost).thenComparing(c->String.join("\u0001",c.source.chain)));
            long exact=row.stream().filter(c->c.state==State.CONFIRMED_GEOMETRY).count();
            var selected=new TreeSet<Integer>();
            for(int i=0;i<Math.min(3,row.size());i++)selected.add(i);
            // Preserve at least one chain alternative when joint candidates
            // dominate the geometry score. All are hypotheses.
            for(int i=0;i<row.size();i++)if(row.get(i).source.chain.size()>1){selected.add(i);break;}
            if(relational){
                int best=-1;double v=Double.POSITIVE_INFINITY;
                for(int i=0;i<row.size();i++){
                    var c=row.get(i);double value=c.cost+pivotCost(a,c.source,b,c.target);
                    if(value<v){v=value;best=i;}
                }
                if(best>=0)selected.add(best);
                // Preserve a distinct hypothesis that restores split influences;
                // geometry-only shortlist previously omitted such chains.
                var shortlisted=new HashSet<String>();
                for(int n=0;n<Math.min(3,row.size());n++)shortlisted.addAll(row.get(n).source.chain);
                best=-1;v=Double.POSITIVE_INFINITY;
                for(int i=0;i<row.size();i++){
                    var c=row.get(i);
                    if(gains.get(c.source.chain)==0||Collections.disjoint(shortlisted,c.source.chain))continue;
                    double value=c.cost+pivotCost(a,c.source,b,c.target);
                    if(value<v){v=value;best=i;}
                }
                if(best>=0)selected.add(best);
            }
            for(int i:selected){
                var c=row.get(i);State state=c.state;
                if(exact>1||i>0&&Math.abs(c.cost-row.get(i-1).cost)<=EPS||i+1<row.size()&&Math.abs(c.cost-row.get(i+1).cost)<=EPS)state=State.AMBIGUOUS;
                boolean nested=relations.pairs.stream().anyMatch(p->p.kind==RelationKind.NESTED_COINCIDENT&&
                    (p.first.equals(y.chain.get(0))||p.second.equals(y.chain.get(0))));
                if(nested)state=State.AMBIGUOUS;
                result.add(new Candidate(c.source,c.target,c.cost+(relational?pivotCost(a,c.source,b,c.target):0),state,
                    nested?"coincident nested bounds: competing primary region; all geometry retained":c.reason));
            }
        }
        // Do not allow one source path to be certified for several target regions.
        var conflicts=new HashSet<Integer>();
        for(int i=0;i<result.size();i++)if(result.get(i).state==State.CONFIRMED_GEOMETRY)
            for(int j=i+1;j<result.size();j++)if(result.get(j).state==State.CONFIRMED_GEOMETRY
                    &&!Collections.disjoint(result.get(i).source.chain,result.get(j).source.chain)){conflicts.add(i);conflicts.add(j);}
        for(int i:conflicts){var c=result.get(i);result.set(i,new Candidate(c.source,c.target,c.cost,State.CONFLICT,"overlapping source paths"));}
        var g=new Proposal(a,b,result,relations);
        g.run();
        return new Search(a,b,result,checks,false,g.exhausted||g.tied?List.of():g.best,g.states,g.exhausted,
                g.exhausted?"global proposal budget":g.tied?"multiple equally ranked partial proposals":"finite ranking only; unmatched allowed, no runtime certification");
    }
    /** Restricted global partial assignment of retained hypotheses. Score is
     * a search ordering only; uniqueness is not anatomical evidence. */
    private static final class Proposal {
        static final int LIMIT=50000;
        final Graph source,target;
        final Relations relations;
        final List<List<Candidate>> rows=new ArrayList<>();
        final List<Candidate> picked=new ArrayList<>();
        final Set<String> used=new HashSet<>();
        final double[] upper;
        List<Candidate> best=List.of();
        double score=-1;
        int states;
        boolean exhausted,tied;
        Proposal(Graph a,Graph b,List<Candidate> in,Relations relations){
            source=a;target=b;this.relations=relations;
            var by=new TreeMap<String,List<Candidate>>();
            for(var c:in)by.computeIfAbsent(c.target.chain.get(0),x->new ArrayList<>()).add(c);
            rows.addAll(by.values());
            upper=new double[rows.size()+1];
            for(int i=rows.size()-1;i>=0;i--)upper[i]=upper[i+1]+rows.get(i).stream().mapToDouble(Proposal::reward).max().orElse(0);
        }
        static double reward(Candidate c){return 1/(1+c.cost);}
        static boolean ancestor(Rig r,String a,String b){
            for(String p=r.byId().get(b).parentId().orElse(null);p!=null;p=r.byId().get(p).parentId().orElse(null))if(p.equals(a))return true;
            return false;
        }
        boolean compatible(Candidate c){
            if(c.state==State.CONFLICT||!Collections.disjoint(used,c.source.chain))return false;
            String x=c.source.chain.get(0),y=c.target.chain.get(0);
            // Distinct primary-role assignment cannot be chosen from nested
            // coincident geometry alone. Keep every hypothesis for evaluation.
            if(relations.pairs.stream().anyMatch(p->p.kind==RelationKind.NESTED_COINCIDENT&&(p.first.equals(y)||p.second.equals(y))))return false;
            for(var q:picked){
                String p=q.source.chain.get(0),t=q.target.chain.get(0);
                if(relations.competing(t,y))return false;
                if(ancestor(source.snapshot.rig(),x,p)&&ancestor(target.snapshot.rig(),t,y)
                    ||ancestor(source.snapshot.rig(),p,x)&&ancestor(target.snapshot.rig(),y,t))return false;
            }
            return true;
        }
        void run(){if(rows.size()>32){exhausted=true;return;}visit(0,0);}
        void visit(int i,double value){
            if(exhausted)return;
            if(++states>LIMIT){exhausted=true;return;}
            if(value+upper[i]+EPS<score)return;
            if(i==rows.size()){
                if(value>score+EPS){score=value;best=List.copyOf(picked);tied=false;}
                else if(Math.abs(value-score)<=EPS&&!best.equals(picked))tied=true;
                return;
            }
            for(var c:rows.get(i))if(compatible(c)){
                picked.add(c);used.addAll(c.source.chain);visit(i+1,value+reward(c));
                picked.remove(picked.size()-1);used.removeAll(c.source.chain);
            }
            visit(i+1,value);
        }
    }
}
