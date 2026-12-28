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
}
