package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatch.*;

class RigMatcherTest {
    static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"fixture","explicit synthetic bind");
    static final Evidence U=new Evidence(Evidence.Origin.UNKNOWN,"fixture","unknown observation");
    static Rig.Joint j(String id,String parent,double x,double y,double z){
        return j(id,id,parent,x,y,z,parent==null?Rig.Role.COMPONENT_ROOT:Rig.Role.JOINT,E);
    }
    static Rig.Joint j(String id,String name,String parent,double x,double y,double z,Rig.Role role,Evidence e){
        Vec3 p=new Vec3(x,y,z);return new Rig.Joint(id,name,Optional.ofNullable(parent),role,
                AffineTransform.translation(p),Evidence.Observation.present(p,e),e);
    }
    static ModelSnapshot model(String id,Rig.Joint... nodes){
        Rig rig=new Rig(List.of(nodes));return new ModelSnapshot("fixture",id,Evidence.Observation.absent(E),0,
                Evidence.Observation.present(CoordinateFrame.CANONICAL,E),rig,Evidence.Observation.absent(E),E);
    }
    static ModelSnapshot human(String id,double height,boolean extra) {
        List<Rig.Joint> nodes=new ArrayList<>(List.of(j("base",null,0,0,0),j("trunk","base",0,height,0),
                j("head","trunk",0,height/2,0),j("larm","trunk",-height/2,0,0),j("rarm","trunk",height/2,0,0),
                j("lleg","base",-height/4,-height,0),j("rleg","base",height/4,-height,0)));
        if(extra)nodes.add(j("tail","base",0,0,height));
        return model(id,nodes.toArray(Rig.Joint[]::new));
    }
    static Map<String,String> mapping(RigMatch m){
        Map<String,String> out=new HashMap<>();for(Pair p:m.mapping())out.put(p.sourceId(),p.targetId());return out;
    }
    static Node node(List<Node> ns,String id){return ns.stream().filter(n->n.id().equals(id)).findFirst().orElseThrow();}
    @Test void exactSelfAllComponentsOneAndImmutable(){
        var a=human("biped",1,false);var before=SnapshotFingerprint.of(a);
        var m=RigMatcher.compare(a,a);
        assertTrue(m.exactRig());assertEquals(7,m.mapping().size());assertEquals(1,m.total().orElseThrow(),1e-10);
        assertEquals(1,m.hierarchy().value().orElseThrow(),1e-10);assertEquals(1,m.position().value().orElseThrow(),1e-10);
        assertEquals(1,m.ratio().value().orElseThrow(),1e-10);assertEquals(1,m.coverage().value().orElseThrow(),1e-10);
        assertEquals(before,SnapshotFingerprint.of(a));assertEquals(m,RigMatcher.compare(a,a));
        assertThrows(UnsupportedOperationException.class,()->m.mapping().clear());
    }
    @Test void uniformScaleAndTranslationDoNotDistortRanking(){
        var a=human("biped",1,false);var b=human("larger",3,false);
        var m=RigMatcher.compare(a,b);
        assertFalse(m.exactRig());assertEquals(1,m.total().orElseThrow(),1e-10);
        assertEquals(7,m.mapping().size());
    }
    @Test void endermanLikeVersusBipedShapeDifference(){
        var a=human("biped",1,false);
        var b=model("enderman-shaped-synthetic",j("q",null,0,0,0),j("body","q",0,2,0),j("skull","body",0,.5,0),
                j("left","body",-.5,-2,0),j("right","body",.5,-2,0),
                j("ll","q",-.25,-3,0),j("rr","q",.25,-3,0));
        var m=RigMatcher.compare(a,b);assertEquals("left",mapping(m).get("larm"));
        assertTrue(m.total().isPresent());assertTrue(m.total().getAsDouble()<1);
        assertEquals(7,m.mapping().size());assertEquals(ScaleKind.RIG_AABB,m.scale().kind());
    }
    @Test void spiderLikeAndAsymmetricSameNames(){
        var a=model("asymmetric",j("r",null,0,0,0),j("a","leg","r",-2,0,1,Rig.Role.JOINT,E),
                j("b","leg","r",1,0,2,Rig.Role.JOINT,E),j("c","leg","r",2,0,-1,Rig.Role.JOINT,E));
        var b=model("spider-ish",j("root",null,0,0,0),j("x","leg","root",3,0,-1,Rig.Role.JOINT,E),
                j("y","leg","root",-2,0,1,Rig.Role.JOINT,E),j("z","leg","root",1,0,2,Rig.Role.JOINT,E));
        var m=RigMatcher.compare(a,b);
        assertEquals(Map.of("r","root","a","y","b","z","c","x"),mapping(m));
        assertEquals(m,RigMatcher.compare(a,b));assertTrue(m.total().isPresent());
    }
    @Test void missingBranchCoverageNotEligibility(){
        var m=RigMatcher.compare(human("with-tail",1,true),human("without-tail",1,false));
        assertEquals(State.SOURCE_ONLY,node(m.sourceNodes(),"tail").state());
        assertEquals(14.0/15,m.coverage().value().orElseThrow(),1e-10);assertTrue(m.total().isPresent());
    }
    @Test void duplicateCoincidentNamesAmbiguousNotIdTie(){
        var a=model("a",j("r",null,0,0,0),j("a","same","r",1,0,0,Rig.Role.JOINT,E),
                j("b","same","r",1,0,0,Rig.Role.JOINT,E));
        var b=model("b",j("q",null,0,0,0),j("x","same","q",1,0,0,Rig.Role.JOINT,E),
                j("y","same","q",1,0,0,Rig.Role.JOINT,E));
        var m=RigMatcher.compare(a,b);assertEquals(1,m.mapping().size());assertTrue(m.total().isEmpty());
        assertEquals(State.AMBIGUOUS,node(m.sourceNodes(),"a").state());
        assertEquals(List.of("x","y"),node(m.sourceNodes(),"a").candidates());
        assertFalse(node(m.targetNodes(),"x").unmatchedPossible());
    }
    @Test void managementRootExcludedButActualRootMapped(){
        var a=model("managed",j("manager","",null,0,0,0,Rig.Role.MANAGEMENT_ROOT,E),
                j("body","manager",0,2,0),j("tip","body",1,0,0));
        var b=model("natural",j("root",null,0,0,0),j("end","root",1,0,0));
        var m=RigMatcher.compare(a,b);
        assertEquals(State.MANAGEMENT_ROOT,node(m.sourceNodes(),"manager").state());
        assertEquals("root",mapping(m).get("body"));assertEquals(1,m.coverage().value().orElseThrow(),1e-10);
        assertTrue(m.mapping().get(0).root());assertEquals(1,m.total().orElseThrow(),1e-10);
    }
    @Test void multipleComponentRootsMatchByPosition(){
        var a=model("forest-a",j("r0",null,-2,0,0),j("r1",null,2,0,0),j("t0","r0",0,1,0),j("t1","r1",0,2,0));
        var b=model("forest-b",j("other",null,2,0,0),j("first",null,-2,0,0),j("u1","other",0,2,0),j("u0","first",0,1,0));
        var m=RigMatcher.compare(a,b);assertEquals("first",mapping(m).get("r0"));assertEquals("other",mapping(m).get("r1"));
        assertEquals(4,m.mapping().size());assertTrue(m.total().isPresent());
    }
    @Test void unknownJointAndFrameRemainUnknown(){
        var a=model("unknown",j("root",null,0,0,0),j("maybe","joint","root",1,0,0,Rig.Role.JOINT,U));
        var b=model("known",j("root",null,0,0,0),j("joint","root",1,0,0));
        var m=RigMatcher.compare(a,b);assertTrue(m.total().isEmpty());assertEquals(State.UNKNOWN,node(m.sourceNodes(),"maybe").state());
        var noFrame=new ModelSnapshot(b.provider(),b.modelId(),b.variant(),b.generation(),Evidence.Observation.unknown(U),b.rig(),b.mesh(),E);
        assertTrue(RigMatcher.compare(noFrame,b).total().isEmpty());
    }
    @Test void degenerateScaleAndZeroLengthAreNotPerfectScores(){
        var a=model("zero",j("root",null,0,0,0),j("aux","root",0,0,0));
        var m=RigMatcher.compare(a,a);assertTrue(m.exactRig());assertTrue(m.total().isEmpty());
        assertEquals(ScaleKind.UNKNOWN,m.scale().kind());assertTrue(m.ratio().value().isEmpty());
    }
    @Test void geometryFreeHelperSkipIsExplicit(){
        var a=model("a",j("r",null,0,0,0),j("helper","r",0,0,0),j("tip","helper",1,0,0));
        var mesh=new Mesh(a.rig(),List.of(),List.of(),E);
        a=new ModelSnapshot(a.provider(),a.modelId(),a.variant(),a.generation(),a.sourceFrame(),a.rig(),Evidence.Observation.present(mesh,E),E);
        var b=model("b",j("q",null,0,0,0),j("end","q",1,0,0));
        var m=RigMatcher.compare(a,b);assertEquals("end",mapping(m).get("tip"));
        var pair=m.mapping().stream().filter(p->p.sourceId().equals("tip")).findFirst().orElseThrow();
        assertEquals(List.of("helper"),pair.sourceSkipped());assertEquals(State.SOURCE_ONLY,node(m.sourceNodes(),"helper").state());
        assertEquals(.8,m.coverage().value().orElseThrow(),1e-10);assertTrue(m.total().isPresent());
    }
    @Test void budgetDoesNotMasqueradeAsIncompatibility(){
        var nodes=new ArrayList<Rig.Joint>();nodes.add(j("r",null,0,0,0));
        var other=new ArrayList<Rig.Joint>();other.add(j("q",null,0,0,0));
        for(int i=0;i<33;i++){nodes.add(j("a"+i,"r",i+1,0,0));other.add(j("b"+i,"q",i+1,0,0));}
        var m=RigMatcher.compare(model("a",nodes.toArray(Rig.Joint[]::new)),model("b",other.toArray(Rig.Joint[]::new)));
        assertTrue(m.total().isEmpty());assertEquals(State.UNKNOWN,node(m.sourceNodes(),"a0").state());
        assertTrue(m.notes().stream().anyMatch(n->n.contains("budget")));
    }
    @Test void rankingKeepsLowAndPendingAndUsesStableTies(){
        var target=human("t",1,false);var exact=human("e",1,false);var low=human("l",1,true);
        var pending=model("p",j("r",null,0,0,0));
        var entries=List.of(new RigRanker.Candidate("z",low),new RigRanker.Candidate("a",low),
                new RigRanker.Candidate("exact",exact),new RigRanker.Candidate("pending",pending));
        var ranks=RigRanker.rank(target,entries);
        assertTrue(ranks.get(0).exactRig());assertEquals("exact",ranks.get(0).entries().get(0).id());
        var comparable=ranks.stream().filter(t->!t.exactRig()&&t.comparable()).findFirst().orElseThrow();
        assertEquals(List.of("a","z"),comparable.entries().stream().map(RigRanker.Entry::id).toList());
        assertEquals(4,ranks.stream().mapToInt(t->t.entries().size()).sum());
        assertTrue(ranks.stream().anyMatch(t->!t.comparable()));
    }
    @Test void localMaximumAssignmentBeatsGreedyAndTracksUnmatched(){
        var r=BranchAssignment.solve(new double[][]{{.9,.8},{.85,.1}},2,new BranchAssignment.Budget());
        assertEquals(List.of(1),r.rows().get(0).targets());assertEquals(List.of(0),r.rows().get(1).targets());
        var tie=BranchAssignment.solve(new double[][]{{.7},{.7}},1,new BranchAssignment.Budget());
        assertTrue(tie.rows().get(0).unmatched());assertTrue(tie.rows().get(1).unmatched());
        assertFalse(tie.targetUnmatched().get(0));
    }

    @Test void independentHandCalculatedComponents(){
        var a=model("a",j("r",null,0,0,0),j("a","r",1,0,0),j("b","r",0,2,0));
        var b=model("b",j("q",null,0,0,0),j("x","q",2,0,0),j("y","q",0,2,0));
        var m=RigMatcher.compare(a,b);double sa=Math.sqrt(5),sb=Math.sqrt(8);
        double p=(1+1/(1+Math.abs(1/sa-2/sb))+1/(1+Math.abs(2/sa-2/sb)))/3;
        double r=((1/sa)/(2/sb)+(2/sb)/(2/sa))/2;
        assertEquals(p,m.position().value().orElseThrow(),1e-10);
        assertEquals(r,m.ratio().value().orElseThrow(),1e-10);
        assertEquals((2+p+r)/4,m.total().orElseThrow(),1e-10);
    }
    static ModelSnapshot shaped(String id,boolean swap){
        var c=new SnapshotCapture("fixture",id,Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        c.joint("root","root",null,AffineTransform.IDENTITY,E);
        String a=swap?"x":"a",b=swap?"y":"b";
        c.joint(a,"same","root",AffineTransform.translation(new Vec3(1,0,0)),E);
        c.joint(b,"same","root",AffineTransform.translation(new Vec3(1,0,0)),E);
        shape(c,a,swap?2:1);shape(c,b,swap?1:2);
        return c.finish();
    }
    static void shape(SnapshotCapture c,String owner,double width){
        var corners=List.of(new Vec3(1,0,0),new Vec3(1+width,0,0),new Vec3(1,1,0)).stream()
                .map(p->new SnapshotCapture.Corner(p,Evidence.Observation.<Vec3>unknown(U),Evidence.Observation.<List<Mesh.Uv>>unknown(U))).toList();
        c.face(owner,corners,Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E);
    }
    @Test void actualOwnedShapeBreaksGeometricTieAndRankModesAreSeparate(){
        var a=shaped("a",false);var b=shaped("b",true);var m=RigMatcher.compare(a,b);
        assertEquals("y",mapping(m).get("a"));assertEquals("x",mapping(m).get("b"));
        assertEquals(ScaleKind.MESH_AABB,m.scale().kind());
        assertTrue(m.mapping().stream().flatMap(p->p.evidence().stream()).anyMatch(x->x.contains("owned geometry")));
        var noMesh=new ModelSnapshot(a.provider(),a.modelId(),a.variant(),a.generation(),a.sourceFrame(),a.rig(),Evidence.Observation.absent(E),E);
        var ranks=RigRanker.rank(b,List.of(new RigRanker.Candidate("mesh",a),new RigRanker.Candidate("rig",noMesh)));
        assertEquals(2,ranks.size());assertTrue(ranks.stream().anyMatch(t->t.scaleKind()==ScaleKind.MESH_AABB));
        assertTrue(ranks.stream().anyMatch(t->t.scaleKind()==ScaleKind.RIG_AABB));
    }
    @Test void namesCannotSwapOppositeSides(){
        var a=model("a",j("r",null,0,0,0),j("a","left","r",-1,0,0,Rig.Role.JOINT,E),
                j("b","right","r",1,0,0,Rig.Role.JOINT,E));
        var b=model("b",j("q",null,0,0,0),j("x","right","q",-1,0,0,Rig.Role.JOINT,E),
                j("y","left","q",1,0,0,Rig.Role.JOINT,E));
        var m=RigMatcher.compare(a,b);assertEquals("x",mapping(m).get("a"));assertEquals("y",mapping(m).get("b"));
    }
    @Test void finiteAssignmentOracleAgreesWithAllOptimalAlternatives(){
        Random random=new Random(548903);
        for(int sample=0;sample<100;sample++){
            double[][] w=new double[3][3];
            for(int i=0;i<3;i++)for(int k=0;k<3;k++)w[i][k]=random.nextInt(4)*.25;
            List<int[]> all=new ArrayList<>();enumerate(w,0,new int[3],new boolean[3],all);
            double max=all.stream().mapToDouble(x->sum(w,x)).max().orElseThrow();
            var optimal=all.stream().filter(x->Math.abs(sum(w,x)-max)<1e-9).toList();
            var result=BranchAssignment.solve(w,3,new BranchAssignment.Budget());
            for(int i=0;i<3;i++){
                final int ii=i;
                var real=optimal.stream().map(x->x[ii]).filter(x->x>=0).distinct().sorted().toList();
                assertEquals(real,result.rows().get(i).targets());
                assertEquals(optimal.stream().anyMatch(x->x[ii]<0),result.rows().get(i).unmatched());
            }
            for(int j=0;j<3;j++){final int jj=j;
                assertEquals(optimal.stream().anyMatch(x->Arrays.stream(x).noneMatch(k->k==jj)),result.targetUnmatched().get(j));
            }
        }
    }
    static void enumerate(double[][] w,int i,int[] a,boolean[] used,List<int[]> out){
        if(i==a.length){out.add(a.clone());return;}
        a[i]=-1;enumerate(w,i+1,a,used,out);
        for(int j=0;j<used.length;j++)if(!used[j]&&w[i][j]>0){
            used[j]=true;a[i]=j;enumerate(w,i+1,a,used,out);used[j]=false;
        }
    }
    static double sum(double[][] w,int[] a){double sum=0;for(int i=0;i<a.length;i++)if(a[i]>=0)sum+=w[i][a[i]];return sum;}

    @Test void globalSearchDoesNotBindFlattenedBodyOrMirrorSides(){
        var source=model("deep",j("r",null,0,.7,0),j("hipR","r",.125,0,0),j("hipL","r",-.125,0,0),
                j("spine","r",0,.1,0),j("chest","spine",0,.3,0),j("head","chest",0,.4,0),
                j("armR","chest",.375,.2,0),j("armL","chest",-.375,.2,0),
                j("shinR","hipR",0,-.4,0),j("shinL","hipL",0,-.4,0),
                j("handR","armR",0,-.4,0),j("handL","armL",0,-.4,0));
        var c=new SnapshotCapture("fixture","flat",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        c.joint("root","root",null,AffineTransform.translation(new Vec3(0,1.5,0)),E);
        for(var n:List.of(j("skull","root",0,0,0),j("cross","root",0,-.2,0),j("body","root",0,0,0),
                j("legR","root",.125,-.75,0),j("legL","root",-.125,-.75,0),j("armR","root",.3125,-.125,0),j("armL","root",-.3125,-.125,0)))
            c.joint(n.id(),n.name(),"root",AffineTransform.translation(n.localBind().translation().add(new Vec3(0,1.5,0))),E);
        // Bounds of independent actual face observations; not anatomical labels or full solids.
        for(var pair:List.of("legR","legL","armR","armL")){
            double x=pair.endsWith("R")?1:-1;boolean leg=pair.startsWith("leg");
            double mid=x*(leg?.125:.3125),y=leg?0:.75;
            MeshSkinnerTest.face(c,pair,List.of(new Vec3(mid-.1,y,0),new Vec3(mid+.1,y,0),new Vec3(mid+.1,y+.75,0),new Vec3(mid-.1,y+.75,0)),1);
        }
        MeshSkinnerTest.face(c,"skull",List.of(new Vec3(-.2,1.5,0),new Vec3(.2,1.5,0),new Vec3(.2,2.1,0),new Vec3(-.2,2.1,0)),2);
        MeshSkinnerTest.face(c,"body",List.of(new Vec3(-.2,.7,0),new Vec3(.2,.7,0),new Vec3(.2,1.5,0),new Vec3(-.2,1.5,0)),3);
        var target=c.finish();var m=RigMatcher.compare(source,target);
        assertEquals(Map.of("r","root"),mapping(m));assertTrue(m.total().isEmpty());
        assertTrue(node(m.sourceNodes(),"hipR").candidates().contains("legR"));
        assertFalse(node(m.sourceNodes(),"hipR").candidates().contains("skull"));
        assertFalse(node(m.sourceNodes(),"hipL").candidates().contains("cross"));
        assertFalse(node(m.sourceNodes(),"armR").candidates().contains("armL"));
        assertTrue(node(m.sourceNodes(),"armR").candidates().contains("armR"));
        assertTrue(node(m.sourceNodes(),"head").candidates().contains("skull"));
        assertTrue(node(m.sourceNodes(),"spine").candidates().contains("body"));
        assertEquals(m,RigMatcher.compare(source,target));
    }
    private static ModelSnapshot observedGraph(String prefix,boolean deep,double scale){
        var c=new SnapshotCapture("fixture",prefix,Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        c.joint(prefix+"0","renamed",null,AffineTransform.IDENTITY,E);
        String parent=prefix+"0";
        if(deep)for(int i=0;i<2;i++){
            String id=prefix+"helper"+i;c.joint(id,"renamed",parent,AffineTransform.IDENTITY,E);parent=id;
        }
        // Arbitrary asymmetric multi-direction branches; no names or bilateral pairing.
        List<Vec3> pivots=List.of(new Vec3(2,0,1),new Vec3(-1,0,3),new Vec3(0,2,-1));
        for(int i=0;i<pivots.size();i++){
            String id=prefix+(i+1);Vec3 q=pivots.get(i).scale(scale);
            c.joint(id,"renamed",parent,AffineTransform.translation(q),E);
            double d=.2*scale;
            MeshSkinnerTest.face(c,id,List.of(q.add(new Vec3(0,-d,-d)),q.add(new Vec3(0,d,-d)),q.add(new Vec3(0,d,d)),q.add(new Vec3(0,-d,d))),1);
            MeshSkinnerTest.face(c,id,List.of(q.add(new Vec3(0,-d,-d)),q.add(new Vec3(d,-d,-d)),q.add(new Vec3(d,d,-d)),q.add(new Vec3(0,d,-d))),1);
        }
        return c.finish();
    }
    @Test void globalGraphCertifiesOnlyStableOwnedSegments(){
        var a=observedGraph("a",true,1);var b=observedGraph("b",false,2);
        var m=RigMatcher.compare(a,b);
        assertEquals(Map.of("a0","b0","a1","b1","a2","b2","a3","b3"),mapping(m));
        assertEquals(m,RigMatcher.compare(a,b));assertTrue(m.notes().stream().anyMatch(x->x.contains("exhausted=false")));
    }
}

