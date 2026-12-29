package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SegmentGraphTest {
    private static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"fixture","explicit surface");
    private static final Evidence U=new Evidence(Evidence.Origin.UNKNOWN,"fixture","unobserved skin");
    private static Rig.Joint joint(String id,String parent,Vec3 p){
        return new Rig.Joint(id,"opaque",Optional.ofNullable(parent),parent==null?Rig.Role.COMPONENT_ROOT:Rig.Role.JOINT,
                AffineTransform.translation(p),Evidence.Observation.present(p,E),E);
    }
    private static ModelSnapshot fixture(boolean source,boolean unknown){
        var rig=source?new Rig(List.of(joint("r",null,Vec3.ZERO),joint("a","r",Vec3.ZERO),joint("b","a",new Vec3(1,0,0))))
            :new Rig(List.of(joint("root",null,Vec3.ZERO),joint("leaf","root",Vec3.ZERO)));
        var points=List.of(new Vec3(0,0,0),new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(1,1,0),new Vec3(2,1,0),new Vec3(2,0,0));
        var vertices=new ArrayList<Mesh.Vertex>();
        for(int i=0;i<points.size();i++){
            var skin=unknown&&i==0?new Mesh.Skin(Mesh.Skin.Kind.UNKNOWN,List.of(),U)
                :source&&i==1?new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("a",.5),new Mesh.Influence("b",.5)),E)
                :new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence(source?(i<3?"a":"b"):"leaf",1)),E);
            vertices.add(new Mesh.Vertex(points.get(i),Evidence.Observation.absent(E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skin,E));
        }
        var faces=List.of(new Mesh.Face(List.of(0,1,2),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E),
                new Mesh.Face(List.of(3,4,5),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E));
        return new ModelSnapshot("fixture","opaque",Evidence.Observation.absent(E),7,Evidence.Observation.present(CoordinateFrame.CANONICAL,E),rig,
                Evidence.Observation.present(new Mesh(rig,vertices,faces,E),E),E);
    }
    private static SegmentGraph.Search search(ModelSnapshot s,ModelSnapshot t){
        var b=SegmentGraph.Budget.diagnostic();return SegmentGraph.compare(SegmentGraph.extract(s,b),SegmentGraph.extract(t,b),b);
    }
    private static SegmentGraph.Candidate chain(SegmentGraph.Search search){
        return search.candidates().stream().filter(c->c.source().chain().equals(List.of("a","b"))).findFirst().orElseThrow();
    }
    private static Pose translated(ModelSnapshot s,String id,Vec3 delta){
        var map=new LinkedHashMap<>(Pose.bind(s.rig()).local());map.put(id,map.get(id).multiply(AffineTransform.translation(delta)));return new Pose(s.rig(),map);
    }
    @Test void mixedSupportAndChainAreNotLost(){
        var s=fixture(true,false);var t=fixture(false,false);var graph=search(s,t);
        assertEquals(3,graph.source().regions().size());assertEquals(1,graph.target().regions().size());
        assertTrue(graph.source().regions().stream().anyMatch(r->r.chain().size()==1&&r.mixedMass()>0));
        assertEquals(SegmentGraph.State.CONFIRMED_GEOMETRY,chain(graph).state());
        assertEquals(6,chain(graph).source().fullySupported());
        assertEquals(graph,search(s,t));
    }
    @Test void exactGroupedRigidMotionCanReachIsolatedCpuPreview(){
        var s=fixture(true,false);var t=fixture(false,false);var graph=search(s,t);var fp=SnapshotFingerprint.of(t);
        var out=SegmentMotion.evaluate(graph,chain(graph),List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),
                new SegmentMotion.Sample(1,translated(s,"a",new Vec3(0,1,0)),0)));
        assertEquals(SegmentMotion.Status.PREVIEW,out.status(),out.toString());assertEquals(2,out.targetSamples());
        assertEquals(1,out.maxTargetDisplacement(),1e-8);assertEquals(0,out.maxBindError(),1e-8);
        assertEquals(fp,SnapshotFingerprint.of(t));
    }
    @Test void independentMotionContradictsRigidCompression(){
        var s=fixture(true,false);var graph=search(s,fixture(false,false));
        var out=SegmentMotion.evaluate(graph,chain(graph),List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),
                new SegmentMotion.Sample(1,translated(s,"b",new Vec3(0,1,0)),0)));
        assertEquals(SegmentMotion.Status.REJECT_RIGID,out.status());assertTrue(out.maxDistanceChange()>0);assertEquals(0,out.targetSamples());
    }
    @Test void rootMotionDoesNotBecomeTargetTranslation(){
        var s=fixture(true,false);var graph=search(s,fixture(false,false));
        var out=SegmentMotion.evaluate(graph,chain(graph),List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),
                new SegmentMotion.Sample(1,translated(s,"r",new Vec3(0,1,0)),0)));
        assertEquals(SegmentMotion.Status.RIGID_WITNESS,out.status());assertEquals(0,out.targetSamples());
    }
    @Test void unknownAreaCannotBeCertified(){
        var g=search(fixture(true,true),fixture(false,false));assertFalse(g.source().complete());assertTrue(g.source().unknownArea()>0);
        assertTrue(g.candidates().stream().noneMatch(c->c.state()==SegmentGraph.State.CONFIRMED_GEOMETRY));
    }
    @Test void graphBudgetFailsAtomically(){
        var s=fixture(true,false);var b=new SegmentGraph.Budget(1,20,30,20,20);
        var g=SegmentGraph.extract(s,b);assertTrue(g.frame().isEmpty());assertTrue(g.regions().isEmpty());
        assertTrue(SegmentGraph.compare(g,g,b).exhausted());
    }
    @Test void missingOrUnorderedSamplesStayPending(){
        var s=fixture(true,false);var g=search(s,fixture(false,false));var x=new SegmentMotion.Sample(0,Pose.bind(s.rig()),0);
        assertEquals(SegmentMotion.Status.PENDING,SegmentMotion.evaluate(g,chain(g),List.of(x,x)).status());
    }
    @Test void branchesRemainExplicitAndGlobalProposalIsPartial(){
        var original=fixture(true,false);
        var joints=new ArrayList<>(original.rig().joints());
        joints.add(joint("branch","a",new Vec3(0,0,1)));
        var rig=new Rig(joints);var mesh=original.mesh().value().orElseThrow();
        var source=new ModelSnapshot(original.provider(),original.modelId(),original.variant(),original.generation(),original.sourceFrame(),rig,
                Evidence.Observation.present(new Mesh(rig,mesh.vertices(),mesh.faces(),E),E),E);
        var g=search(source,fixture(false,false));
        assertEquals(List.of("branch"),chain(g).source().externalChildren());
        assertFalse(g.proposalExhausted());assertEquals(1,g.proposal().size());
        assertEquals(List.of("a","b"),g.proposal().get(0).source().chain());
    }
    @Test void differentGenerationCannotProduceProposal(){
        var s=fixture(true,false);var t=fixture(false,false);
        var newer=new ModelSnapshot(t.provider(),t.modelId(),t.variant(),t.generation()+1,t.sourceFrame(),t.rig(),t.mesh(),t.evidence());
        var g=search(s,newer);assertTrue(g.exhausted());assertTrue(g.proposal().isEmpty());
    }
    private static ModelSnapshot nested(){
        var rig=new Rig(List.of(joint("r",null,Vec3.ZERO),joint("inner","r",Vec3.ZERO),joint("outer","r",Vec3.ZERO)));
        var vertices=new ArrayList<Mesh.Vertex>();var faces=new ArrayList<Mesh.Face>();
        for(var id:List.of("inner","outer")){
            double d=id.equals("inner")?1:2;int start=vertices.size();
            for(var p:List.of(new Vec3(-d,-d,0),new Vec3(d,-d,0),new Vec3(0,d,0)))
                vertices.add(new Mesh.Vertex(p,Evidence.Observation.absent(E),Evidence.Observation.absent(E),
                    Evidence.Observation.absent(E),new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence(id,1)),E),E));
            faces.add(new Mesh.Face(List.of(start,start+1,start+2),Evidence.Observation.present(id,E),
                Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E));
        }
        return new ModelSnapshot("fixture","nested",Evidence.Observation.absent(E),7,Evidence.Observation.present(CoordinateFrame.CANONICAL,E),rig,
            Evidence.Observation.present(new Mesh(rig,vertices,faces,E),E),E);
    }
    @Test void nestedCoincidentRegionsAreCompetingNotDeleted(){
        var s=nested();var fp=SnapshotFingerprint.of(s);var g=search(fixture(true,false),s);
        var r=SegmentGraph.relationships(g.target()).pairs().get(0);
        assertEquals(SegmentGraph.RelationKind.NESTED_COINCIDENT,r.kind());assertFalse(r.inherited());
        assertEquals(2,g.target().regions().size());
        assertTrue(g.candidates().stream().allMatch(c->c.state()==SegmentGraph.State.AMBIGUOUS));
        assertTrue(g.proposal().isEmpty());
        assertEquals(fp,SnapshotFingerprint.of(s));
        assertTrue(g.candidates().stream().anyMatch(c->c.target().chain().contains("inner")));
        assertTrue(g.candidates().stream().anyMatch(c->c.target().chain().contains("outer")));
    }
    @Test void coincidentBoundsDoNotProveSameMotion(){
        var s=nested();var g=search(s,s).source();
        var samples=List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),new SegmentMotion.Sample(1,translated(s,"outer",new Vec3(0,1,0)),0));
        assertEquals(1,SegmentMotion.relative(g,samples).size());
        assertEquals(1,SegmentMotion.relative(g,samples).get(0).maxRelativeDelta(),1e-8);
        assertEquals(0,SegmentMotion.relative(g,List.of(samples.get(0),new SegmentMotion.Sample(1,Pose.bind(s.rig()),0))).get(0).maxRelativeDelta(),1e-8);
    }
    @Test void ablationKeepsMixedAndDescendantMotionDistinct(){
        var s=fixture(true,false);var g=search(s,s).source();
        var a=SegmentMotion.attribute(g,List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),
            new SegmentMotion.Sample(1,translated(s,"b",new Vec3(0,2,0)),0)));
        assertEquals(3,a.joints().size());
        var b=a.joints().stream().filter(x->x.joint().equals("b")).findFirst().orElseThrow();
        assertEquals(3,b.directVertices());assertEquals(1,b.mixedVertices());assertEquals(2,b.outsideVertices());
        assertEquals(2,b.direct(),1e-8);assertEquals(1,b.mixed(),1e-8);assertEquals(0,b.outside(),1e-8);
        var parent=SegmentMotion.attribute(g,List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),
            new SegmentMotion.Sample(1,translated(s,"a",new Vec3(0,1,0)),0))).joints().stream().filter(x->x.joint().equals("a")).findFirst().orElseThrow();
        assertEquals(1,parent.descendant(),1e-8);
        assertEquals(1,parent.mixed(),1e-8);
        assertEquals(0,parent.interaction(),1e-8);
    }
    @Test void ablationRejectsForeignPoseAndUnobservedSupport(){
        var s=fixture(true,false);var t=fixture(false,false);var g=search(s,t).source();
        assertTrue(SegmentMotion.attribute(g,List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),
            new SegmentMotion.Sample(1,Pose.bind(t.rig()),0))).joints().isEmpty());
        var u=fixture(true,true);
        assertTrue(SegmentMotion.attribute(search(u,t).source(),List.of(new SegmentMotion.Sample(0,Pose.bind(u.rig()),0),
            new SegmentMotion.Sample(1,Pose.bind(u.rig()),0))).joints().isEmpty());
    }
    @Test void nonCommutingParentMotionExposesContextDependence(){
        var s=fixture(true,false);var g=search(s,s).source();var map=new LinkedHashMap<>(Pose.bind(s.rig()).local());
        var quarter=AffineTransform.fromColumns(new Vec3(0,1,0),new Vec3(-1,0,0),new Vec3(0,0,1),Vec3.ZERO);
        map.put("a",quarter);map.put("b",map.get("b").multiply(AffineTransform.translation(new Vec3(1,0,0))));
        var a=SegmentMotion.attribute(g,List.of(new SegmentMotion.Sample(0,Pose.bind(s.rig()),0),new SegmentMotion.Sample(1,new Pose(s.rig(),map),0)));
        var b=a.joints().stream().filter(x->x.joint().equals("b")).findFirst().orElseThrow();
        assertTrue(b.interaction()>1);assertEquals(0,b.outside(),1e-8);
    }
    @Test void sharedWeightsRecoveredOnlyAcrossActualChain(){
        var g=search(fixture(true,false),fixture(false,false));
        assertEquals(1,SegmentGraph.recoveredVertices(g.source(),chain(g).source()));
        assertTrue(g.source().regions().stream().filter(r->r.chain().size()==1).allMatch(r->SegmentGraph.recoveredVertices(g.source(),r)==0));
    }
    @Test void branchFitSeparatesFiniteBlendAndIndependentBranchCounterexample(){
        var original=fixture(true,false);var joints=new ArrayList<>(original.rig().joints());
        joints.add(joint("branch","a",new Vec3(1,0,0)));
        var rig=new Rig(joints);var prev=original.mesh().value().orElseThrow();
        var vertices=new ArrayList<>(prev.vertices());var faces=new ArrayList<>(prev.faces());int start=vertices.size();
        for(var point:List.of(new Vec3(1,0,0),new Vec3(1,1,0),new Vec3(1,0,1)))
            vertices.add(new Mesh.Vertex(point,Evidence.Observation.absent(E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),
                new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence("branch",1)),E),E));
        faces.add(new Mesh.Face(List.of(start,start+1,start+2),Evidence.Observation.present("branch",E),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E));
        var s=new ModelSnapshot(original.provider(),original.modelId(),original.variant(),original.generation(),original.sourceFrame(),rig,
            Evidence.Observation.present(new Mesh(rig,vertices,faces,E),E),E);
        var g=search(s,fixture(false,false)).source();var region=g.regions().stream().filter(r->r.chain().equals(List.of("a","b"))).findFirst().orElseThrow();
        var samples=new ArrayList<SegmentMotion.Sample>();
        for(int time=0;time<3;time++){
            var map=new LinkedHashMap<>(Pose.bind(rig).local());
            map.put("b",map.get("b").multiply(AffineTransform.translation(new Vec3(time,0,0))));
            map.put("branch",map.get("branch").multiply(AffineTransform.translation(new Vec3(time*.5,0,0))));
            samples.add(new SegmentMotion.Sample(time,new Pose(rig,map),0));
        }
        var fit=SegmentMotion.branchFits(g,region,samples).get(0);
        assertTrue(fit.state().startsWith("FINITE_TWO_CARRIER_FIT_ONLY"));
        assertEquals(3,fit.vertices());assertEquals(0,fit.maxHoldoutError(),1e-8);
        var map=new LinkedHashMap<>(samples.get(1).pose().local());map.put("branch",map.get("branch").multiply(AffineTransform.translation(new Vec3(0,1,0))));
        samples.set(1,new SegmentMotion.Sample(1,new Pose(rig,map),0));
        var fail=SegmentMotion.branchFits(g,region,samples).get(0);
        assertTrue(fail.state().startsWith("REJECT_CONSTANT_TWO_CARRIER"));assertEquals(3,fail.infeasible());
        assertEquals(1,fail.maxHoldoutError(),1e-8);
    }
    private static ModelSnapshot branchBox(boolean source){
        var rig=source?new Rig(List.of(joint("r",null,Vec3.ZERO),joint("a","r",Vec3.ZERO),joint("b","a",new Vec3(2,0,0)),joint("helper","a",new Vec3(2,.1,0)),joint("socket","b",new Vec3(1,0,0))))
            :new Rig(List.of(joint("r",null,Vec3.ZERO),joint("leaf","r",Vec3.ZERO)));
        var positions=List.of(new Vec3(0,-.5,-.5),new Vec3(0,.5,-.5),new Vec3(0,.5,.5),new Vec3(0,-.5,.5),
            new Vec3(4,-.5,-.5),new Vec3(4,.5,-.5),new Vec3(4,.5,.5),new Vec3(4,-.5,.5));
        var vs=new ArrayList<Mesh.Vertex>();
        for(int i=0;i<8;i++){
            var w=!source?List.of(new Mesh.Influence("leaf",1)):i<4?List.of(new Mesh.Influence("a",1)):
                List.of(new Mesh.Influence("b",.75),new Mesh.Influence("helper",.25));
            vs.add(new Mesh.Vertex(positions.get(i),Evidence.Observation.present(new Vec3(0,1,0),E),
                Evidence.Observation.absent(E),Evidence.Observation.absent(E),new Mesh.Skin(w.size()==1?Mesh.Skin.Kind.RIGID:Mesh.Skin.Kind.WEIGHTED,w,E),E));
        }
        var fs=new ArrayList<Mesh.Face>();
        for(var indices:List.of(List.of(0,1,2,3),List.of(4,7,6,5),List.of(0,4,5,1),List.of(1,5,6,2),List.of(2,6,7,3),List.of(3,7,4,0)))
            fs.add(new Mesh.Face(indices,Evidence.Observation.present(source?"a":"leaf",E),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E));
        return new ModelSnapshot("fixture","branch-box",Evidence.Observation.absent(E),7,Evidence.Observation.present(CoordinateFrame.CANONICAL,E),rig,
            Evidence.Observation.present(new Mesh(rig,vs,fs,E),E),E);
    }
    private static RigMatch explicitProximal(ModelSnapshot s,ModelSnapshot t,boolean confirm){
        var m=RigMatcher.compare(s,t);
        return new RigMatch(m.source(),m.target(),false,m.scale(),m.sourceNodes(),m.targetNodes(),
            confirm?List.of(new RigMatch.Pair("a","leaf",false,List.of(),List.of(),OptionalDouble.empty(),List.of("independent fixture correspondence"))):List.of(),
            m.hierarchy(),m.position(),m.ratio(),m.coverage(),m.total(),m.notes());
    }
    private static List<SegmentMotion.Sample> branchSamples(ModelSnapshot s){
        var samples=new ArrayList<SegmentMotion.Sample>();
        for(int i=0;i<5;i++){
            var local=new LinkedHashMap<>(Pose.bind(s.rig()).local());
            double theta=i*.15,c=Math.cos(theta),z=Math.sin(theta);
            var rotation=AffineTransform.fromColumns(new Vec3(c,z,0),new Vec3(-z,c,0),new Vec3(0,0,1),Vec3.ZERO);
            local.put("helper",local.get("helper").multiply(rotation));
            local.put("r",AffineTransform.translation(new Vec3(i,0,0)));
            samples.add(new SegmentMotion.Sample(i,new Pose(s.rig(),local),0));
        }
        return samples;
    }
    @Test void branchRegionRequiresIndependentBindingAndMeasuresHoldout(){
        var s=branchBox(true);var t=branchBox(false);var g=search(s,t);var candidate=chain(g);
        var result=BranchRegionMotion.inspect(g,candidate,explicitProximal(s,t,false),branchSamples(s));
        assertEquals("PENDING",result.state());assertEquals(0,result.virtuals());
        assertEquals(3,result.comparisons().size());assertTrue(result.comparisons().get(1).holdoutPosition()>0);
        assertEquals(0,result.comparisons().get(2).holdoutPosition(),1e-8);
        assertTrue(result.roles().stream().anyMatch(r->r.joint().equals("helper")&&r.mixed()>0));
        assertTrue(result.roles().stream().anyMatch(r->r.joint().equals("socket")&&r.state().contains("UNKNOWN")));
    }
    @Test void exactIndependentBranchCanReachLocalCpuWithoutRootMotion(){
        var s=branchBox(true);var t=branchBox(false);var g=search(s,t);var fp=SnapshotFingerprint.of(t);
        var result=BranchRegionMotion.inspect(g,chain(g),explicitProximal(s,t,true),branchSamples(s));
        assertEquals("LOCAL_REFERENCE_ONLY",result.state(),result.toString());
        assertEquals(2,result.virtuals());assertEquals(5,result.samples());
        assertEquals(0,result.bindPosition(),1e-8);assertEquals(0,result.targetPosition(),1e-8);
        assertEquals(0,result.targetNormal(),1e-8);assertEquals(0,result.outside(),1e-8);
        assertEquals(fp,SnapshotFingerprint.of(t));
    }
    @Test void nonAffineInteriorHasCornerIndependentLowerBound(){
        var a=Vec3.ZERO;var b=new Vec3(2,0,0);var c=new Vec3(0,2,0);
        assertEquals(0,RegionSurfaceTransfer.triangleLowerBound(a,b,c,new Vec3(1,0,0),.5,.5,0),1e-8);
        assertEquals(.5,RegionSurfaceTransfer.triangleLowerBound(a,b,c,new Vec3(1,1,0),.5,.5,0),1e-8);
    }
    private static ModelSnapshot widerBox(){
        var t=branchBox(false);var m=t.mesh().value().orElseThrow();
        var vs=m.vertices().stream().map(v->new Mesh.Vertex(new Vec3(v.position().x()*2,v.position().y()*1.5,v.position().z()),v.normal(),v.uvSets(),v.color(),v.skin(),v.evidence())).toList();
        return new ModelSnapshot(t.provider(),t.modelId(),t.variant(),t.generation(),t.sourceFrame(),t.rig(),Evidence.Observation.present(new Mesh(t.rig(),vs,m.faces(),E),E),E);
    }
    @Test void differentShapeGetsSurfaceExperimentButNeverAdmission(){
        var s=branchBox(true);var t=widerBox();var g=search(s,t);var fp=SnapshotFingerprint.of(t);
        var r=RegionSurfaceTransfer.inspect(g,chain(g),explicitProximal(s,t,false),branchSamples(s));
        assertEquals("FIELD_DIAGNOSTIC_PENDING",r.state(),r.toString());
        assertFalse(r.oldProximal());assertTrue(r.oriented());assertTrue(r.separated());
        assertEquals(8,r.targetUnique());assertEquals(0,r.targetInterior());assertEquals(24,r.usableTriangles());
        assertEquals(4,r.fits().size());assertEquals(3,r.train());assertEquals(2,r.holdout());
        assertEquals(0,r.bindError(),1e-8);assertTrue(r.fits().get(0).holdoutSurface()>0);
        assertEquals(fp,SnapshotFingerprint.of(t));
    }
    @Test void foreignSurfaceSampleRemainsPending(){
        var s=branchBox(true);var t=widerBox();var g=search(s,t);var samples=new ArrayList<>(branchSamples(s));
        samples.set(2,new SegmentMotion.Sample(2,Pose.bind(t.rig()),0));
        var r=RegionSurfaceTransfer.inspect(g,chain(g),explicitProximal(s,t,false),samples);
        assertEquals("PENDING",r.state());assertTrue(r.fits().isEmpty());
    }
    @Test void axialRefinementPreservesBindAndIsBounded(){
        var t=widerBox();var fp=SnapshotFingerprint.of(t);var m=t.mesh().value().orElseThrow();
        var r=LocalMeshSubdivision.split(t,"leaf",4);
        assertEquals(20,r.uniquePositions());assertEquals(24,r.addedVertices());assertEquals(18,r.regionFaces().size());
        assertEquals(0,r.areaError(),1e-8);assertEquals(0,CpuSkinner.deform(r.mesh(),Pose.bind(t.rig())).maxDisplacement(),1e-8);
        assertEquals(m.vertices(),r.mesh().vertices().subList(0,m.vertices().size()));assertEquals(fp,SnapshotFingerprint.of(t));
        boolean refused=false;try{LocalMeshSubdivision.split(t,"leaf",9);}catch(IllegalArgumentException expected){refused=true;}assertTrue(refused);
    }
    @Test void refinementRunsActualCpuWithoutCertifyingRegion(){
        var s=branchBox(true);var t=widerBox();var g=search(s,t);var fp=SnapshotFingerprint.of(t);
        var r=RegionSurfaceTransfer.inspect(g,chain(g),explicitProximal(s,t,false),branchSamples(s));
        assertEquals("FIELD_DIAGNOSTIC_PENDING",r.state());assertEquals(8,r.refinements().size());
        var a=r.refinements().stream().filter(x->x.mode().equals("affine-field")&&x.bands()==4).findFirst().orElseThrow();
        assertEquals("CPU_HYPOTHESIS_PENDING",a.state(),a.toString());assertEquals(2,a.virtuals());assertEquals(5,a.samples());assertEquals(0,a.bindPosition(),1e-8);
        assertEquals(0,a.outside(),1e-8);assertEquals(fp,SnapshotFingerprint.of(t));
        var b=r.refinements().stream().filter(x->x.mode().equals("rotation-fk")&&x.bands()==4).findFirst().orElseThrow();
        assertEquals("CPU_HYPOTHESIS_PENDING",b.state(),b.toString());assertEquals(0,b.lengthDrift(),1e-8);
    }
    @Test void featureCutsPreserveConformingBoundary(){
        var t=widerBox();var r=LocalMeshSubdivision.split(t,"leaf",List.of(.2,.65));
        assertEquals(16,r.uniquePositions());assertEquals(16,r.addedVertices());assertEquals(14,r.regionFaces().size());
        assertEquals(0,r.areaError(),1e-8);
        assertEquals(4L,r.regionVertices().stream().map(i->r.mesh().vertices().get(i).position()).distinct().filter(p->Math.abs(p.x()-1.6)<1e-8).count());
    }
    @Test void isolatedRotationDoesNotApproximateUnrelatedSourceJoint(){
        var s=branchBox(true);var old=s.mesh().value().orElseThrow();var joints=new ArrayList<>(s.rig().joints());
        var stretch=AffineTransform.fromColumns(new Vec3(2,0,0),new Vec3(0,1,0),new Vec3(0,0,1),new Vec3(0,3,0));
        joints.add(new Rig.Joint("unrelated","",Optional.of("r"),Rig.Role.JOINT,stretch,Evidence.Observation.present(stretch.translation(),E),E));
        var rig=new Rig(joints);s=new ModelSnapshot(s.provider(),s.modelId(),s.variant(),s.generation(),s.sourceFrame(),rig,
            Evidence.Observation.present(new Mesh(rig,old.vertices(),old.faces(),E),E),E);
        var t=widerBox();var g=search(s,t);var result=RegionSurfaceTransfer.inspect(g,chain(g),explicitProximal(s,t,false),branchSamples(s));
        var r=result.refinements().stream().filter(x->x.mode().equals("rotation-fk")&&x.bands()==2).findFirst().orElseThrow();
        assertEquals("CPU_HYPOTHESIS_PENDING",r.state(),r.toString());assertEquals(0,r.lengthDrift(),1e-8);
    }
    @Test void regionMotionDecompositionSeparatesResidualModes(){
        var s=branchBox(true);var t=widerBox();var g=search(s,t);var m=explicitProximal(s,t,false);
        // Pure rigid sample set.
        var pure=RegionMotionDecomposition.analyze(g,chain(g),m,branchSamples(s));
        assertEquals("DECOMPOSITION_DIAGNOSTIC_PENDING",pure.state());
        assertEquals(RegionMotionDecomposition.ResidualKind.PURE_RIGID,pure.dominantResidual());
        assertEquals(0,pure.maxRotationLengthDrift(),1e-12);
        assertEquals(0,pure.maxAffVsRotVertDisp(),1e-12);

        // Small diagonal scale quantization (~3e-5, like CE clips) with zero shear/translation.
        var scaledSamples=new ArrayList<>(branchSamples(s));
        var sLocal=new LinkedHashMap<>(scaledSamples.get(1).pose().local());
        var b=s.rig().byId().get("a").localBind();
        var diag=AffineTransform.fromColumns(new Vec3(1.00003,0,0),new Vec3(0,0.99997,0),new Vec3(0,0,1),Vec3.ZERO);
        sLocal.put("a",b.multiply(diag));
        scaledSamples.set(1,new SegmentMotion.Sample(1,new Pose(s.rig(),sLocal),0));
        var scaled=RegionMotionDecomposition.analyze(g,chain(g),m,scaledSamples);
        assertEquals(RegionMotionDecomposition.ResidualKind.SCALE_ONLY_SMALL,scaled.dominantResidual(),scaled.toString());
        assertTrue(scaled.maxLocalScaleDev()>2e-5);
        assertTrue(scaled.maxShear()<1e-12);
        assertTrue(scaled.maxAffVsRotVertDisp()<2e-4);
        assertEquals(0,scaled.maxRotationLengthDrift(),1e-12);

        // Dynamic helper translation (like EF elbow slide).
        var transSamples=new ArrayList<>(branchSamples(s));
        var tLocal=new LinkedHashMap<>(transSamples.get(1).pose().local());
        tLocal.put("a",b.multiply(AffineTransform.fromColumns(new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1),new Vec3(0,0.08,0))));
        transSamples.set(1,new SegmentMotion.Sample(1,new Pose(s.rig(),tLocal),0));
        var trans=RegionMotionDecomposition.analyze(g,chain(g),m,transSamples);
        assertEquals(RegionMotionDecomposition.ResidualKind.HELPER_TRANSLATION,trans.dominantResidual());
        assertTrue(trans.maxLocalTranslation()>0.07);
        assertTrue(trans.maxAffVsRotVertDisp()>0.05);

        // Foreign pose fails closed to PENDING.
        var bad=new ArrayList<>(branchSamples(s));
        bad.set(2,new SegmentMotion.Sample(2,Pose.bind(t.rig()),0));
        assertEquals("PENDING",RegionMotionDecomposition.analyze(g,chain(g),m,bad).state());
    }
    @Test void regionPartHingeSplitsSeamAndFailsClosed(){
        var s=branchBox(true);var t=widerBox();var g=search(s,t);var m=explicitProximal(s,t,false);
        var fp=SnapshotFingerprint.of(t);
        var r=RegionPartHinge.inspect(g,chain(g),m,branchSamples(s));
        // branchBox uses helper/mixed weights on the lower quad; fail closed cleanly without mutating target.
        assertEquals(fp,SnapshotFingerprint.of(t));
        if(r.state().equals("PART_HINGE_DIAGNOSTIC_PENDING")){
            assertEquals(0,r.bindPosition(),1e-12);
            assertEquals(0,r.lengthDrift(),1e-12);
            assertEquals(0,r.opposed());
        }else{
            assertEquals("PENDING",r.state());
        }
        // Foreign pose must always fail closed.
        var bad=new ArrayList<>(branchSamples(s));
        bad.set(2,new SegmentMotion.Sample(2,Pose.bind(t.rig()),0));
        assertEquals("PENDING",RegionPartHinge.inspect(g,chain(g),m,bad).state());
    }
    @Test void bodyRegionMatcherAndCommonRigBuilderFailClosedAndShareRig(){
        var s=branchBox(true);var t=widerBox();
        // Flat direct hub vs solid leaf box refuses forced homology cleanly.
        var bm=BodyRegionMatcher.match(s,t);
        assertEquals("NON_HOMOLOGOUS_PENDING",bm.state(),bm.toString());
        assertEquals("PENDING",CommonBodyRigBuilder.build(t,bm,List.of()).state());

        // Self-match on a complete target snapshot with nested accessory proves common 3-action rig invariants.
        var ev=new Evidence(Evidence.Origin.AUTHORED,"test","synthetic body");
        var root=new Rig.Joint("root","",Optional.empty(),Rig.Role.JOINT,AffineTransform.IDENTITY,Evidence.Observation.present(Vec3.ZERO,ev),ev);
        var torsoJ=new Rig.Joint("torso","",Optional.of("root"),Rig.Role.JOINT,AffineTransform.translation(new Vec3(0,1.0,0)),Evidence.Observation.present(new Vec3(0,1.0,0),ev),ev);
        var armJ=new Rig.Joint("arm","",Optional.of("root"),Rig.Role.JOINT,AffineTransform.translation(new Vec3(-0.375,1.25,0)),Evidence.Observation.present(new Vec3(-0.375,1.25,0),ev),ev);
        var armSubJ=new Rig.Joint("arm_dist","",Optional.of("arm"),Rig.Role.JOINT,AffineTransform.translation(new Vec3(0,-0.375,0)),Evidence.Observation.present(new Vec3(0,-0.375,0),ev),ev);
        var hatJ=new Rig.Joint("hat","",Optional.of("root"),Rig.Role.JOINT,AffineTransform.translation(new Vec3(0,0,0)),Evidence.Observation.present(Vec3.ZERO,ev),ev);
        var rig=new Rig(List.of(root,torsoJ,armJ,armSubJ,hatJ));
        var vs=new ArrayList<Mesh.Vertex>();var fs=new ArrayList<Mesh.Face>();
        double[][] boxes={
            {-0.25,0.75,-0.125, 0.25,1.50,0.125},   // torso
            {-0.53,0.75,-0.125,-0.28,1.50,0.125},   // arm (elongated 3:1, separated from hat)
            {-0.28,0.72,-0.155, 0.28,1.53,0.155}    // hat (nested accessory enclosing torso)
        };
        String[] owners={"torso","arm","hat"};
        int[][] qidx={{0,3,2,1},{4,5,6,7},{0,1,5,4},{3,7,6,2},{0,4,7,3},{1,2,6,5}};
        Vec3[] qn={new Vec3(0,0,-1),new Vec3(0,0,1),new Vec3(0,-1,0),new Vec3(0,1,0),new Vec3(-1,0,0),new Vec3(1,0,0)};
        for(int bi=0;bi<3;bi++){
            double[] b=boxes[bi];
            Vec3[] c={new Vec3(b[0],b[1],b[2]),new Vec3(b[3],b[1],b[2]),new Vec3(b[3],b[4],b[2]),new Vec3(b[0],b[4],b[2]),
                      new Vec3(b[0],b[1],b[5]),new Vec3(b[3],b[1],b[5]),new Vec3(b[3],b[4],b[5]),new Vec3(b[0],b[4],b[5])};
            var skin=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence(owners[bi],1.0)),ev);
            for(int qi=0;qi<qidx.length;qi++){
                var idx=new ArrayList<Integer>();
                for(int k:qidx[qi]){idx.add(vs.size());vs.add(new Mesh.Vertex(c[k],Evidence.Observation.present(qn[qi],ev),Evidence.Observation.absent(ev),Evidence.Observation.absent(ev),skin,ev));}
                fs.add(new Mesh.Face(idx,Evidence.Observation.present(owners[bi],ev),Evidence.Observation.absent(ev),Evidence.Observation.absent(ev),ev));
            }
        }
        var snap=new ModelSnapshot("test","synth-body",Evidence.Observation.absent(ev),1,Evidence.Observation.absent(ev),rig,Evidence.Observation.present(new Mesh(rig,vs,fs,ev),ev),ev);
        var bm2=BodyRegionMatcher.match(snap,snap);
        assertEquals("FULL_BODY_DIAGNOSTIC_PENDING",bm2.state(),bm2.toString());
        assertEquals(List.of("hat"),bm2.nestedAccessories());
        var local1=new LinkedHashMap<>(Pose.bind(rig).local());
        local1.put("arm",armJ.localBind().multiply(new Quaternion(Math.sin(0.25),0,0,Math.cos(0.25)).rotationMatrix()));
        var samples=List.of(new SegmentMotion.Sample(0,Pose.bind(rig),0),new SegmentMotion.Sample(1,new Pose(rig,local1),0));
        var built=CommonBodyRigBuilder.build(snap,bm2,List.of(
            new CommonBodyRigBuilder.ActionInput("GUARD_BREAK",snap,samples),
            new CommonBodyRigBuilder.ActionInput("EXECUTION",snap,samples),
            new CommonBodyRigBuilder.ActionInput("ASSASSINATION",snap,samples)));
        assertEquals("COMMON_3ACTION_BODY_DIAGNOSTIC_PENDING",built.state(),built.toString());
        assertEquals(3,built.actionReports().size());
        assertEquals(1,built.nestedAttached());
        assertEquals(0,built.bindPositionError(),1e-12);
        assertEquals(0,built.bindNormalError(),1e-12);
        for(var ar:built.actionReports()){
            assertEquals(0,ar.invertedNormals());
            assertEquals(0,ar.maxJointLengthDrift(),1e-12);
            assertEquals(0,ar.maxRawWeightError(),1e-12);
            assertTrue(ar.maxVertexDisplacement()>0.05);
        }
        // Empty action list must fail closed.
        assertEquals("PENDING",CommonBodyRigBuilder.build(snap,bm2,List.of()).state());

        // Approach B (ReferenceRigFitter) preserves exact source hierarchy and DOFs on identical input.
        var fitB=ReferenceRigFitter.fit(snap,bm2,List.of(
            new CommonBodyRigBuilder.ActionInput("GUARD_BREAK",snap,samples),
            new CommonBodyRigBuilder.ActionInput("EXECUTION",snap,samples),
            new CommonBodyRigBuilder.ActionInput("ASSASSINATION",snap,samples)),
            CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET).result();
        assertEquals("REF_FIT_3ACTION_DIAGNOSTIC_PENDING",fitB.state(),fitB.toString());
        assertEquals(rig.joints().size(),fitB.fittedJoints());
        assertEquals(0,fitB.bindPositionError(),1e-12);
        assertEquals(0,fitB.bindNormalError(),1e-12);
        for(var ar:fitB.actionReports()){
            assertEquals(0,ar.invertedNormals());
            assertEquals(0,ar.maxJointLengthDrift(),1e-12);
            assertEquals(0,ar.maxRawWeightError(),1e-12);
            assertTrue(ar.maxVertexDisplacement()>0.05);
        }
        assertEquals("PENDING",ReferenceRigFitter.fit(t,bm,List.of(),CommonBodyRigBuilder.RootTransferMode.ROTATION_ONLY).result().state());
    }

    private static ModelSnapshot synthPlanarModel(String id, boolean wingAlongX, AffineTransform wingLocalRot){
        var rootJ=new Rig.Joint("r","r",Optional.empty(),Rig.Role.JOINT,AffineTransform.IDENTITY,Evidence.Observation.present(Vec3.ZERO,E),E);
        var bodyJ=new Rig.Joint("body","body",Optional.of("r"),Rig.Role.JOINT,AffineTransform.IDENTITY,Evidence.Observation.present(Vec3.ZERO,E),E);
        var wPosR=wingAlongX?new Vec3(0.20,0.5,0.0):new Vec3(0.20,0.5,0.20);
        var wPosL=wingAlongX?new Vec3(-0.20,0.5,0.0):new Vec3(-0.20,0.5,0.20);
        var wLocalR=AffineTransform.fromColumns(wingLocalRot.columnX(),wingLocalRot.columnY(),wingLocalRot.columnZ(),wPosR);
        var wLocalL=AffineTransform.fromColumns(wingLocalRot.columnX(),wingLocalRot.columnY(),wingLocalRot.columnZ(),wPosL);
        var wingR=new Rig.Joint("flap_r","flap_r",Optional.of("body"),Rig.Role.JOINT,wLocalR,Evidence.Observation.present(wPosR,E),E);
        var wingL=new Rig.Joint("flap_l","flap_l",Optional.of("body"),Rig.Role.JOINT,wLocalL,Evidence.Observation.present(wPosL,E),E);
        var rig=new Rig(List.of(rootJ,bodyJ,wingR,wingL));
        var vs=new ArrayList<Mesh.Vertex>();var fs=new ArrayList<Mesh.Face>();
        var bodyS=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("body",1.0)),E);
        var wingRS=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("flap_r",1.0)),E);
        var wingLS=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("flap_l",1.0)),E);
        // 3D solid body box [-0.2,0.2] x [0,1] x [-0.2,0.2]
        Vec3[] c={new Vec3(-0.2,0,-0.2),new Vec3(0.2,0,-0.2),new Vec3(0.2,1,-0.2),new Vec3(-0.2,1,-0.2),
                  new Vec3(-0.2,0,0.2),new Vec3(0.2,0,0.2),new Vec3(0.2,1,0.2),new Vec3(-0.2,1,0.2)};
        int[][] qidx={{0,3,2,1},{4,5,6,7},{0,1,5,4},{3,7,6,2},{0,4,7,3},{1,2,6,5}};
        Vec3[] qn={new Vec3(0,0,-1),new Vec3(0,0,1),new Vec3(0,-1,0),new Vec3(0,1,0),new Vec3(-1,0,0),new Vec3(1,0,0)};
        for(int qi=0;qi<qidx.length;qi++){
            var idx=new ArrayList<Integer>();
            for(int k:qidx[qi]){idx.add(vs.size());vs.add(new Mesh.Vertex(c[k],Evidence.Observation.present(qn[qi],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),bodyS,E));}
            fs.add(new Mesh.Face(idx,Evidence.Observation.present("body",E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),E));
        }
        // Right & left flat 2D planar appendages with one zero-area degenerate side quad on flap_r.
        double[] sides={1.0,-1.0};
        String[] names={"flap_r","flap_l"};
        Mesh.Skin[] skins={wingRS,wingLS};
        for(int si=0;si<2;si++){
            double s=sides[si];
            var nrm=wingAlongX?new Vec3(0,0,s):new Vec3(1,0,0);
            int base=vs.size();
            if(wingAlongX){
                vs.add(new Mesh.Vertex(new Vec3(0.20*s,0.3,0.0),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                vs.add(new Mesh.Vertex(new Vec3(1.00*s,0.3,0.0),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                vs.add(new Mesh.Vertex(new Vec3(1.00*s,0.7,0.0),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                vs.add(new Mesh.Vertex(new Vec3(0.20*s,0.7,0.0),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                fs.add(new Mesh.Face(List.of(base,base+1,base+2,base+3),Evidence.Observation.present(names[si],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),E));
            }else{
                vs.add(new Mesh.Vertex(new Vec3(0.20*s,0.3,0.20),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                vs.add(new Mesh.Vertex(new Vec3(0.20*s,0.3,1.00),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                vs.add(new Mesh.Vertex(new Vec3(0.20*s,0.7,1.00),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                vs.add(new Mesh.Vertex(new Vec3(0.20*s,0.7,0.20),Evidence.Observation.present(nrm,E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),skins[si],E));
                fs.add(new Mesh.Face(List.of(base,base+3,base+2,base+1),Evidence.Observation.present(names[si],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),E));
            }
            if(si==0){
                fs.add(new Mesh.Face(List.of(base,base,base+1,base+1),Evidence.Observation.present(names[si],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),E));
            }
        }
        var mesh=new Mesh(rig,vs,fs,E);
        return new ModelSnapshot("test",id,Evidence.Observation.absent(E),0,Evidence.Observation.absent(E),rig,Evidence.Observation.present(mesh,E),E);
    }

    @Test void planarBindAlignmentPreservesMotionDirectionAcrossFrames(){
        // Source appendages extend along +-X with a rotated local joint frame; target rests along +Z (90 deg offset).
        var srcFrame=AffineTransform.fromColumns(new Vec3(0,0,1),new Vec3(1,0,0),new Vec3(0,1,0),Vec3.ZERO);
        var src=synthPlanarModel("src",true,srcFrame);
        var tgt=synthPlanarModel("tgt",false,AffineTransform.IDENTITY);
        var bm=BodyRegionMatcher.match(src,tgt);
        assertEquals("FULL_BODY_DIAGNOSTIC_PENDING",bm.state(),bm.reason());

        // Animate right appendage from -90 deg (closed along +Z) to 0 deg (open along +X) in model space around +Y.
        var sr=src.rig();
        var sSamples=new ArrayList<SegmentMotion.Sample>();
        double[] angles={-Math.PI/2.0,-Math.PI/4.0,0.0};
        for(int i=0;i<angles.length;i++){
            double half=angles[i]*0.5;
            var yawR=new Quaternion(0,Math.sin(half),0,Math.cos(half)).rotationMatrix();
            var yawL=new Quaternion(0,Math.sin(-half),0,Math.cos(-half)).rotationMatrix();
            var m=new LinkedHashMap<>(Pose.bind(sr).model());
            var bR=sr.modelBind().get("flap_r");
            var rR=yawR.multiply(bR);
            m.put("flap_r",AffineTransform.fromColumns(rR.columnX(),rR.columnY(),rR.columnZ(),bR.translation()));
            var bL=sr.modelBind().get("flap_l");
            var rL=yawL.multiply(bL);
            m.put("flap_l",AffineTransform.fromColumns(rL.columnX(),rL.columnY(),rL.columnZ(),bL.translation()));
            sSamples.add(new SegmentMotion.Sample(i,Pose.fromModel(sr,m),0));
        }

        var art=ReferenceRigFitter.fit(tgt,bm,
            List.of(new CommonBodyRigBuilder.ActionInput("FLAP",src,sSamples)),
            CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
        assertEquals("REF_FIT_3ACTION_DIAGNOSTIC_PENDING",art.result().state(),art.result().reason());
        assertEquals(2,art.bindAlignRotations().size(),"expected planar bind alignment rotations for both wings");
        assertEquals(0.0,art.result().bindPositionError(),1e-12);
        var ar=art.result().actionReports().get(0);
        assertEquals(0,ar.invertedNormals(),"non-degenerate faces must not report normal inversion");
        assertTrue(ar.degenerateFaces()>0,"degenerate zero-area face must be reported separately");

        var sm=src.mesh().value().orElseThrow();
        var fm=art.fittedMesh();
        for(String wj:List.of("flap_r","flap_l")){
            for(var s:sSamples){
                var sDef=CpuSkinner.deform(sm,s.pose());
                var fPose=ReferenceRigFitter.applySourcePose(art.fittedRig(),sr,s.pose(),
                    art.sourceMotionRoot(),CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET,
                    art.localTransScale(),art.bindAlignRotations());
                var fDef=CpuSkinner.deform(fm,fPose);
                Vec3 sPivot=s.pose().model().get(wj).translation();
                Vec3 fPivot=fPose.model().get(wj).translation();
                Vec3 sDir=Vec3.ZERO; int sc=0;
                for(var f:sm.faces())if(f.ownerJoint().value().filter(wj::equals).isPresent())for(int vi:f.indices()){sDir=sDir.add(sDef.vertices().get(vi).position().subtract(sPivot));sc++;}
                Vec3 fDir=Vec3.ZERO; int fc=0;
                for(var f:fm.faces())if(f.ownerJoint().value().filter(wj::equals).isPresent())for(int vi:f.indices()){fDir=fDir.add(fDef.vertices().get(vi).position().subtract(fPivot));fc++;}
                sDir=sDir.scale(1.0/sc).normalized();
                fDir=fDir.scale(1.0/fc).normalized();
                assertTrue(sDir.dot(fDir)>0.99,"expected "+wj+" direction to match source, dot="+sDir.dot(fDir));
            }
        }
    }

    @Test void extraUnmatchedAppendageIsPreservedPassivelyWithoutForcing(){
        var srcFrame=AffineTransform.IDENTITY;
        var src=synthPlanarModel("src_base",true,srcFrame);
        // Build target with the same body + 2 wings, PLUS a 2-segment hierarchical unmatched tail chain
        // (extra_tail -> extra_tail_tip) to verify multi-part hierarchy preservation without flattening.
        var tr=src.rig();
        var tJoints=new ArrayList<>(tr.joints());
        var tailPos=new Vec3(0.0,0.2,0.20);
        var tipLocal=new Vec3(0.0,0.0,0.08);
        tJoints.add(new Rig.Joint("extra_tail","extra_tail",Optional.of("body"),Rig.Role.JOINT,
            AffineTransform.translation(tailPos),Evidence.Observation.present(tailPos,E),E));
        tJoints.add(new Rig.Joint("extra_tail_tip","extra_tail_tip",Optional.of("extra_tail"),Rig.Role.JOINT,
            AffineTransform.translation(tipLocal),Evidence.Observation.present(tipLocal,E),E));
        var tRig=new Rig(tJoints);
        var sm=src.mesh().value().orElseThrow();
        var tVs=new ArrayList<>(sm.vertices());
        var tFs=new ArrayList<>(sm.faces());
        int[][] qidx={{0,3,2,1},{4,5,6,7},{0,1,5,4},{3,7,6,2},{0,4,7,3},{1,2,6,5}};
        Vec3[] qn={new Vec3(0,0,-1),new Vec3(0,0,1),new Vec3(0,-1,0),new Vec3(0,1,0),new Vec3(-1,0,0),new Vec3(1,0,0)};
        double[][] eboxes={{-0.05,0.15,0.20,0.05,0.27,0.28},{-0.04,0.17,0.28,0.04,0.25,0.34}};
        String[] enames={"extra_tail","extra_tail_tip"};
        for(int bi=0;bi<2;bi++){
            double[] eb=eboxes[bi];
            var es=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence(enames[bi],1.0)),E);
            Vec3[] tc={new Vec3(eb[0],eb[1],eb[2]),new Vec3(eb[3],eb[1],eb[2]),new Vec3(eb[3],eb[4],eb[2]),new Vec3(eb[0],eb[4],eb[2]),
                       new Vec3(eb[0],eb[1],eb[5]),new Vec3(eb[3],eb[1],eb[5]),new Vec3(eb[3],eb[4],eb[5]),new Vec3(eb[0],eb[4],eb[5])};
            for(int qi=0;qi<qidx.length;qi++){
                var idx=new ArrayList<Integer>();
                for(int k:qidx[qi]){idx.add(tVs.size());tVs.add(new Mesh.Vertex(tc[k],Evidence.Observation.present(qn[qi],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),es,E));}
                tFs.add(new Mesh.Face(idx,Evidence.Observation.present(enames[bi],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),E));
            }
        }
        var tgt=new ModelSnapshot("test","tgt_with_tail",Evidence.Observation.absent(E),0,Evidence.Observation.absent(E),tRig,Evidence.Observation.present(new Mesh(tRig,tVs,tFs,E),E),E);

        var bm=BodyRegionMatcher.match(src,tgt);
        assertEquals("PARTIAL_BODY_DIAGNOSTIC_PENDING",bm.state(),bm.reason());
        assertEquals(List.of("extra_tail","extra_tail_tip"),bm.unmatchedTargets());

        var sr=src.rig();
        var bodyYaw=new Quaternion(0,Math.sin(0.25),0,Math.cos(0.25)).rotationMatrix();
        var m1=new LinkedHashMap<>(Pose.bind(sr).local());
        m1.put("body",sr.byId().get("body").localBind().multiply(bodyYaw));
        var samples=List.of(new SegmentMotion.Sample(0,Pose.bind(sr),0),new SegmentMotion.Sample(1,new Pose(sr,m1),0));
        var actions=List.of(new CommonBodyRigBuilder.ActionInput("TURN",src,samples));

        // Strict default fit must still refuse unmatched regions.
        assertEquals("PENDING",ReferenceRigFitter.fit(tgt,bm,actions,CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET).result().state());

        // Explicit preservation mode keeps full hierarchy: body -> ext:extra_tail -> ext:extra_tail_tip.
        var art=ReferenceRigFitter.fitPreservingUnmatched(tgt,bm,actions,CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
        assertEquals("REF_FIT_WITH_PRESERVED_EXTRA_PENDING",art.result().state(),art.result().reason());
        assertEquals(2,art.result().preservedExtraParts());
        assertTrue(art.fittedRig().byId().containsKey("ext:extra_tail"));
        assertTrue(art.fittedRig().byId().containsKey("ext:extra_tail_tip"));
        assertEquals(Optional.of("body"),art.fittedRig().byId().get("ext:extra_tail").parentId());
        assertEquals(Optional.of("ext:extra_tail"),art.fittedRig().byId().get("ext:extra_tail_tip").parentId());
        assertEquals(0.0,art.result().bindPositionError(),1e-12);
        var ar=art.result().actionReports().get(0);
        assertEquals(0.0,ar.maxJointLengthDrift(),1e-12);
        assertEquals(0,ar.invertedNormals());

        // Verify both segments rigidly follow the rotated torso while holding exact hierarchical local bind transforms.
        var p1=ReferenceRigFitter.applySourcePose(art.fittedRig(),sr,samples.get(1).pose(),
            art.sourceMotionRoot(),CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET,
            art.localTransScale(),art.bindAlignRotations());
        var expectedTail=p1.model().get("body").multiply(art.fittedRig().byId().get("ext:extra_tail").localBind());
        var expectedTip=expectedTail.multiply(art.fittedRig().byId().get("ext:extra_tail_tip").localBind());
        assertEquals(0.0,p1.model().get("ext:extra_tail").translation().subtract(expectedTail.translation()).length(),1e-12);
        assertEquals(0.0,p1.model().get("ext:extra_tail_tip").translation().subtract(expectedTip.translation()).length(),1e-12);
    }

    @Test void rotatedArticulatedLimbsUnderEmptyRootAreNotAggregated(){
        var yaw=new Quaternion(0,Math.sin(0.35),0,Math.cos(0.35)).rotationMatrix();
        var root=new Rig.Joint("r","",Optional.empty(),Rig.Role.JOINT,AffineTransform.IDENTITY,Evidence.Observation.present(Vec3.ZERO,E),E);
        var limbR=new Rig.Joint("leg_r","leg_r",Optional.of("r"),Rig.Role.JOINT,
            AffineTransform.fromColumns(yaw.columnX(),yaw.columnY(),yaw.columnZ(),new Vec3(0.4,0.5,0)),
            Evidence.Observation.present(new Vec3(0.4,0.5,0),E),E);
        var limbL=new Rig.Joint("leg_l","leg_l",Optional.of("r"),Rig.Role.JOINT,
            AffineTransform.fromColumns(yaw.columnX(),yaw.columnY(),yaw.columnZ(),new Vec3(-0.4,0.5,0)),
            Evidence.Observation.present(new Vec3(-0.4,0.5,0),E),E);
        var rig=new Rig(List.of(root,limbR,limbL));
        var vs=new ArrayList<Mesh.Vertex>();var fs=new ArrayList<Mesh.Face>();
        int[][] qidx={{0,3,2,1},{4,5,6,7},{0,1,5,4},{3,7,6,2},{0,4,7,3},{1,2,6,5}};
        Vec3[] qn={new Vec3(0,0,-1),new Vec3(0,0,1),new Vec3(0,-1,0),new Vec3(0,1,0),new Vec3(-1,0,0),new Vec3(1,0,0)};
        double[][] boxes={{0.35,0.2,-0.1,0.95,0.6,0.1},{-0.95,0.2,-0.1,-0.35,0.6,0.1}};
        String[] owners={"leg_r","leg_l"};
        for(int bi=0;bi<2;bi++){
            double[] b=boxes[bi];
            var sk=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence(owners[bi],1.0)),E);
            Vec3[] c={new Vec3(b[0],b[1],b[2]),new Vec3(b[3],b[1],b[2]),new Vec3(b[3],b[4],b[2]),new Vec3(b[0],b[4],b[2]),
                      new Vec3(b[0],b[1],b[5]),new Vec3(b[3],b[1],b[5]),new Vec3(b[3],b[4],b[5]),new Vec3(b[0],b[4],b[5])};
            for(int qi=0;qi<qidx.length;qi++){
                var idx=new ArrayList<Integer>();
                for(int k:qidx[qi]){idx.add(vs.size());vs.add(new Mesh.Vertex(c[k],Evidence.Observation.present(qn[qi],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),sk,E));}
                fs.add(new Mesh.Face(idx,Evidence.Observation.present(owners[bi],E),Evidence.Observation.absent(E),Evidence.Observation.absent(E),E));
            }
        }
        var snap=new ModelSnapshot("test","posed_limbs",Evidence.Observation.absent(E),0,Evidence.Observation.absent(E),rig,Evidence.Observation.present(new Mesh(rig,vs,fs,E),E),E);
        var agg=BodyRegionMatcher.analyzeAggregated(snap);
        assertEquals(0,agg.aggregatedLeafCount(),"independently movable rotated limbs under empty root must not aggregate");
        assertEquals(0,agg.remainingConflicts());
        assertEquals(2L,agg.parts().stream().filter(p->p.kind()==BodyRegionMatcher.PartKind.PRIMARY_SOLID).count());
    }
}
