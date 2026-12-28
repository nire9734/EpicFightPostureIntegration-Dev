package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatcherTest.*;
import static dev.nire9734.epicfightposture.animation.core.PoseRetargeterTest.vector;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.*;

class MeshSkinnerTest {
    static ModelSnapshot withMesh(ModelSnapshot s,List<Mesh.Vertex> vertices,List<Mesh.Face> faces){
        return new ModelSnapshot(s.provider(),s.modelId(),s.variant(),s.generation(),s.sourceFrame(),s.rig(),
                Evidence.Observation.present(new Mesh(s.rig(),vertices,faces,E),E),E);
    }
    static ModelSnapshot box(double... breaks){
        var c=new SnapshotCapture("fixture","box",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        c.joint("a","a",null,AffineTransform.IDENTITY,E);
        c.joint("b","b","a",AffineTransform.translation(new Vec3(2,0,0)),E);
        c.joint("side","side","a",AffineTransform.translation(new Vec3(0,1,1)),E);
        // Closed asymmetric cross-section and distinct face-local UV seams.
        double[][] yz={{-.2,-.3},{.4,-.3},{.4,.1},{-.2,.1}};
        for(int k=0;k+1<breaks.length;k++)for(int j=0;j<4;j++){
            int next=(j+1)%4;
            face(c,"a",List.of(point(breaks[k],yz[j]),point(breaks[k+1],yz[j]),point(breaks[k+1],yz[next]),point(breaks[k],yz[next])),j);
        }
        var ends=new ArrayList<Vec3>();for(var y:yz)ends.add(point(breaks[0],y));face(c,"a",ends,4);
        ends=new ArrayList<>();for(int j=3;j>=0;j--)ends.add(point(breaks[breaks.length-1],yz[j]));face(c,"a",ends,5);
        // Separate other-owner geometry; its shape is not part of the closed witness.
        face(c,"side",List.of(new Vec3(0,1,1),new Vec3(.2,1,1),new Vec3(0,1.2,1)),6);
        return c.finish();
    }
    static Vec3 point(double x,double[] yz){return new Vec3(x,yz[0],yz[1]);}
    static void face(SnapshotCapture c,String owner,List<Vec3> ps,int material){
        Vec3 n=ps.get(1).subtract(ps.get(0)).cross(ps.get(2).subtract(ps.get(0))).normalized();
        var corners=ps.stream().map(p->new SnapshotCapture.Corner(p,Evidence.Observation.present(n,E),
                Evidence.Observation.present(List.of(new Mesh.Uv(p.x()+material,p.y()+p.z()),new Mesh.Uv(p.x()*2,p.z())),E))).toList();
        c.face(owner,corners,Evidence.Observation.present("material"+material,E),Evidence.Observation.present("layer"+material,E),E);
    }
    static RigAugmenter.Result identity(ModelSnapshot t){
        var r=augment(t,List.of(new Request(Action.GUARD_BREAK,"identity",t,RigMatcher.compare(t,t),List.of())));
        assertEquals(RigAugmenter.Status.SUCCESS,r.status(),r.reason());return r;
    }
    static MeshSkinner.Result build(ModelSnapshot t,RigAugmenter.Result a){
        var result=MeshSkinner.build(t,a);assertEquals(MeshSkinner.Status.SUCCESS,result.status(),result.reason());return result;
    }
    static MeshSkinner.Result virtual(ModelSnapshot t){return build(t,RigAugmenterTest.run(RigAugmenterTest.source(.5),t));}
    static void rejected(MeshSkinner.Result r,MeshSkinner.Status s){
        assertEquals(s,r.status(),r.reason());assertTrue(r.mesh().isEmpty());assertTrue(r.metrics().isEmpty());assertTrue(r.edgeOrigins().isEmpty());assertTrue(r.sourceFaces().isEmpty());
    }
    @Test void identityRigPreservesAllAttributesAndTopology(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var r=build(t,identity(t));var m=r.mesh().orElseThrow();
        assertEquals(raw.vertices(),m.vertices());assertEquals(raw.faces(),m.faces());assertEquals(0,r.metrics().orElseThrow().splitFaces());
        assertEquals(0,r.metrics().orElseThrow().maxBindPositionError(),1e-12);assertEquals(0,r.metrics().orElseThrow().maxBindNormalError(),1e-12);
        assertEquals(SnapshotFingerprint.of(t),r.source());assertEquals(SnapshotFingerprint.rigOf(t.rig()),r.targetRigDigest());
    }
    @Test void originalWeightedSkinRetainedAndLbsMatchesAnalytic(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        var skin=new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("a",.25),new Mesh.Influence("b",.75)),E);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),skin,v.evidence()));
        t=withMesh(t,vs,raw.faces());var m=build(t,identity(t)).mesh().orElseThrow();assertEquals(skin,m.vertices().get(0).skin());
        var pose=PoseRetargeterTest.translate(m.rig(),"b",new Vec3(0,2,0));
        vector(v.position().add(new Vec3(0,1.5,0)),CpuSkinner.deform(m,pose).vertices().get(0).position());
    }
    @Test void splitLocalAttributesAndWeightsPreserved(){
        var t=box(0,2);var before=SnapshotFingerprint.of(t);var raw=t.mesh().value().orElseThrow();
        var r=virtual(t);var m=r.mesh().orElseThrow();var q=r.metrics().orElseThrow();
        assertEquals(4,q.splitFaces());assertEquals(raw.faces().size()+12,m.faces().size());
        assertEquals(2,q.maxInfluences());assertEquals(0,q.maxWeightError(),1e-12);
        assertEquals(0,q.maxAreaError(),1e-12);assertEquals(0,q.maxBindPositionError(),1e-12);assertEquals(0,q.maxBindNormalError(),1e-12);
        for(int i=0;i<raw.vertices().size();i++){
            var a=raw.vertices().get(i);var b=m.vertices().get(i);
            assertEquals(a.position(),b.position());assertEquals(a.normal(),b.normal());assertEquals(a.uvSets(),b.uvSets());assertEquals(a.color(),b.color());
        }
        for(int i=0;i<m.faces().size();i++){
            var a=raw.faces().get(r.sourceFaces().get(i));var b=m.faces().get(i);
            assertEquals(a.ownerJoint(),b.ownerJoint());assertEquals(a.material(),b.material());assertEquals(a.textureLayer(),b.textureLayer());
        }
        int mixed=0;
        for(var e:r.edgeOrigins()){
            var a=m.vertices().get(e.first());var b=m.vertices().get(e.second());var v=m.vertices().get(e.vertex());double f=e.fraction();
            vector(a.position().scale(1-f).add(b.position().scale(f)),v.position());
            var u=a.uvSets().value().orElseThrow();var w=b.uvSets().value().orElseThrow();var uv=v.uvSets().value().orElseThrow();
            for(int i=0;i<u.size();i++){assertEquals(u.get(i).u()*(1-f)+w.get(i).u()*f,uv.get(i).u(),1e-12);assertEquals(u.get(i).v()*(1-f)+w.get(i).v()*f,uv.get(i).v(),1e-12);}
            vector(a.normal().value().orElseThrow().scale(1-f).add(b.normal().value().orElseThrow().scale(f)),v.normal().value().orElseThrow());
            if(v.skin().influences().size()==2){mixed++;assertEquals(.5,v.skin().influences().get(0).weight(),1e-12);}
        }
        assertTrue(mixed>0);assertEquals(before,SnapshotFingerprint.of(t));
        System.out.println("F7_NUMERIC synthetic split "+q+" mixedAppended="+mixed);
    }
    @Test void alreadyPartitionedPolygonsNeedNoSplit(){
        var t=box(0,.75,1,1.25,2);var r=virtual(t);
        assertEquals(0,r.metrics().orElseThrow().splitFaces());assertTrue(r.edgeOrigins().isEmpty());
        assertEquals(t.mesh().value().orElseThrow().faces(),r.mesh().orElseThrow().faces());
        assertEquals(2,r.metrics().orElseThrow().maxInfluences());
    }
    @Test void sourceSeamsRemainCoincidentAndOtherOwnerUnaffected(){
        var t=box(0,2);var r=virtual(t);var m=r.mesh().orElseThrow();
        String joint=m.rig().byId().keySet().stream().filter(id->!t.rig().byId().containsKey(id)).findFirst().orElseThrow();
        var pose=PoseRetargeterTest.rotate(m.rig(),joint,new Vec3(0,0,1),.6);
        var d=CpuSkinner.deform(m,pose);Map<Vec3,Vec3> positions=new HashMap<>();
        for(int i=0;i<m.vertices().size();i++){
            var v=m.vertices().get(i);var moved=d.vertices().get(i).position();
            if(v.skin().influences().stream().anyMatch(w->w.jointId().equals("side")))vector(v.position(),moved);
            else {Vec3 previous=positions.putIfAbsent(v.position(),moved);if(previous!=null)vector(previous,moved);}
        }
        assertTrue(d.maxDisplacement()>.1);
    }
    @Test void f5AndF6UseExactExpandedRigAndIndependentPose(){
        var s=RigAugmenterTest.source(.5);var t=box(0,2);var req=RigAugmenterTest.demand(Action.GUARD_BREAK,s,t,"bend");
        var a=augment(t,List.of(req));var plan=PoseRetargeter.prepare(req,a,Set.of()).plan().orElseThrow();
        var m=build(t,a).mesh().orElseThrow();var source=PoseRetargeterTest.rotate(s.rig(),"mid",new Vec3(0,0,1),.6);
        var p=PoseRetargeterTest.solve(plan,source).pose().orElseThrow();var direct=CpuSkinner.deform(m,p);
        var clip=PoseClipTest.generate(PoseClipTest.clip(s.rig(),"mid",PoseClip.Interpolation.SLERP),plan,60).clip().orElseThrow();
        var c0=CpuSkinner.deform(m,clip.sample(0,PoseClip.Side.RIGHT));
        var c1=CpuSkinner.deform(m,clip.sample(.6/2.8,PoseClip.Side.RIGHT));
        assertEquals(0,c0.maxDisplacement(),1e-8);assertTrue(direct.maxDisplacement()>.1);
        for(int i=0;i<m.vertices().size();i++)vector(direct.vertices().get(i).position(),c1.vertices().get(i).position());
        var c2=CpuSkinner.deform(m,clip.sample(.6/2.8+.0001,PoseClip.Side.RIGHT));
        double step=0;for(int i=0;i<m.vertices().size();i++)step=Math.max(step,c1.vertices().get(i).position().subtract(c2.vertices().get(i).position()).length());
        assertTrue(step>0&&step<.001);
        System.out.println("F7_NUMERIC F5/F6 maxDisplacement="+direct.maxDisplacement()+" adjacentTimeVertexDelta="+step);
    }
    @Test void multipleVirtualKnotsUseOnlyNeighbourWeights(){
        var t=box(0,2);var a=augment(t,List.of(RigAugmenterTest.demand(Action.GUARD_BREAK,RigAugmenterTest.source(.25),t,"first"),
                RigAugmenterTest.demand(Action.EXECUTION,RigAugmenterTest.source(.75),t,"second")));
        var r=build(t,a);Set<String> influenced=new HashSet<>();
        for(var v:r.mesh().orElseThrow().vertices()){
            assertTrue(v.skin().influences().size()<=2);v.skin().influences().forEach(w->influenced.add(w.jointId()));
        }
        assertTrue(a.virtuals().stream().allMatch(v->influenced.contains(v.id())));
        assertFalse(influenced.contains("b"));
    }
    @Test void unknownSkinAndOwnerAreNeverInvented(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),new Mesh.Skin(Mesh.Skin.Kind.UNKNOWN,List.of(),E),E));
        var unknown=withMesh(t,vs,raw.faces());rejected(MeshSkinner.build(unknown,identity(unknown)),MeshSkinner.Status.PENDING);
        var fs=new ArrayList<>(raw.faces());var f=fs.get(0);fs.set(0,new Mesh.Face(f.indices(),Evidence.Observation.unknown(U),f.material(),f.textureLayer(),E));
        var unknownOwner=withMesh(t,raw.vertices(),fs);rejected(MeshSkinner.build(unknownOwner,identity(unknownOwner)),MeshSkinner.Status.PENDING);
    }
    @Test void observedUnskinnedOwnerCanBeRigid(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),new Mesh.Skin(Mesh.Skin.Kind.UNSKINNED,List.of(),E),E));
        t=withMesh(t,vs,raw.faces());assertEquals(List.of(new Mesh.Influence("a",1)),build(t,identity(t)).mesh().orElseThrow().vertices().get(0).skin().influences());
    }
    @Test void invalidWeightsAndUnknownJointRejected(){
        assertThrows(IllegalArgumentException.class,()->new Mesh.Influence("a",-1));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Influence("a",Double.NaN));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("a",.2)),E));
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence("missing",1)),E),E));
        assertThrows(IllegalArgumentException.class,()->new Mesh(raw.rig(),vs,raw.faces(),E));
    }
    @Test void degenerateGeometryAndNonfiniteRejected(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var fs=new ArrayList<>(raw.faces());var f=fs.get(0);
        fs.set(0,new Mesh.Face(List.of(0,0,1),f.ownerJoint(),f.material(),f.textureLayer(),E));
        var bad=withMesh(t,raw.vertices(),fs);rejected(MeshSkinner.build(bad,identity(bad)),MeshSkinner.Status.REJECTED);
        assertThrows(IllegalArgumentException.class,()->new Vec3(Double.POSITIVE_INFINITY,0,0));
    }
    @Test void forgedAugmentationAndWrongPoseRigRejected(){
        var t=box(0,2);var a=RigAugmenterTest.run(RigAugmenterTest.source(.5),t);
        var v=a.virtuals().get(0);var forged=new RigAugmenter.Virtual(v.id(),v.parent(),v.child(),v.fraction(),v.position(),v.geometryOwner(),List.of(0));
        var bad=new RigAugmenter.Result(a.status(),t,a.rig(),a.bindings(),List.of(forged),"forged witness");
        rejected(MeshSkinner.build(t,bad),MeshSkinner.Status.PENDING);
        var m=build(t,a).mesh().orElseThrow();assertThrows(IllegalArgumentException.class,()->CpuSkinner.deform(m,Pose.bind(t.rig())));
        var other=box(0,2);rejected(MeshSkinner.build(other,a),MeshSkinner.Status.REJECTED);
    }
    @Test void authoredWeightInsideWitnessIsNotReplaced(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),
                new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("a",.5),new Mesh.Influence("b",.5)),E),E));
        t=withMesh(t,vs,raw.faces());rejected(MeshSkinner.build(t,RigAugmenterTest.run(RigAugmenterTest.source(.5),t)),MeshSkinner.Status.PENDING);
    }
    @Test void mixedUvEvidenceCannotBeFabricated(){
        var t=box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),Evidence.Observation.unknown(U),v.color(),v.skin(),E));
        t=withMesh(t,vs,raw.faces());rejected(MeshSkinner.build(t,RigAugmenterTest.run(RigAugmenterTest.source(.5),t)),MeshSkinner.Status.PENDING);
    }

    static ModelSnapshot terminalBox(boolean closed,boolean competing,boolean centered){
        var c=new SnapshotCapture("fixture","terminal",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        c.joint("root","root",null,AffineTransform.IDENTITY,E);
        c.joint("a","a","root",AffineTransform.translation(new Vec3(0,centered?0:.1,0)),E);
        if(competing)c.joint("other","other","root",AffineTransform.IDENTITY,E);
        Vec3[] p={new Vec3(0,-.2,-.2),new Vec3(2,-.2,-.2),new Vec3(2,.2,-.2),new Vec3(0,.2,-.2),
                new Vec3(0,-.2,.2),new Vec3(2,-.2,.2),new Vec3(2,.2,.2),new Vec3(0,.2,.2)};
        int[][] fs={{0,1,2,3},{4,7,6,5},{0,4,5,1},{1,5,6,2},{2,6,7,3},{3,7,4,0}};
        for(int i=0;i<(closed?6:5);i++)face(c,"a",Arrays.stream(fs[i]).mapToObj(k->p[k]).toList(),i);
        if(competing)face(c,"other",List.of(new Vec3(1,-.1,-.1),new Vec3(1.5,.1,.1),new Vec3(1.8,.1,-.1)),7);
        return c.finish();
    }
    @Test void terminalAnchorIsOptInAndPreservesBindMesh(){
        var s=model("chain",j("root",null,0,0,0),j("a","root",0,0,0),j("mid","a",.5,0,0),j("tip","mid",.5,0,0));
        var t=terminalBox(true,false,true);
        var req=new Request(Action.GUARD_BREAK,"terminal",s,RigAugmenterTest.anchors(s,t,Map.of("root","root","a","a"),Set.of()),List.of(new Required("mid","bend")));
        assertEquals(RigAugmenter.Status.PENDING,augment(t,List.of(req)).status());
        var a=augmentTerminal(t,List.of(req));assertEquals(RigAugmenter.Status.SUCCESS,a.status(),a.reason());
        var v=a.virtuals().get(0);assertTrue(v.terminal());assertEquals(new Vec3(2,0,0),v.terminalEnd().orElseThrow());
        assertEquals(new Vec3(1,0,0),v.position());
        var skin=build(t,a);var metrics=skin.metrics().orElseThrow();
        assertEquals(0,metrics.maxBindPositionError(),1e-10);assertEquals(0,metrics.maxBindNormalError(),1e-10);
        assertEquals(0,metrics.maxAreaError(),1e-10);assertTrue(metrics.splitFaces()>0);
        assertEquals(PoseRetargeter.Status.PENDING,PoseRetargeter.prepare(req,a,Set.of()).status());
        var mesh=skin.mesh().orElseThrow();var p=PoseRetargeterTest.rotate(mesh.rig(),v.id(),new Vec3(0,0,1),.3);
        assertTrue(CpuSkinner.deform(mesh,p).maxDisplacement()>.1);
        System.out.println("F4_TERMINAL synthetic "+metrics);
    }
    @Test void terminalWitnessRejectsOpenCompetingAndOffAxis(){
        assertFalse(TerminalGeometry.inspect(terminalBox(false,false,true),"a").independent());
        assertFalse(TerminalGeometry.inspect(terminalBox(true,true,true),"a").independent());
        var offset=TerminalGeometry.inspect(terminalBox(true,false,false),"a");
        assertTrue(offset.independent(),offset.reason());assertEquals(new Vec3(2,.1,0),offset.candidate().orElseThrow().end());
        var valid=TerminalGeometry.inspect(terminalBox(true,false,true),"a");assertTrue(valid.independent(),valid.reason());
    }
    @Test void terminalAmbiguousSourceNotPromoted(){
        var s=model("fork",j("root",null,0,0,0),j("a","root",0,0,0),j("mid","a",.5,0,0),j("tip","mid",.5,0,0),j("other","mid",.3,.3,0));
        var t=terminalBox(true,false,true);
        var req=new Request(Action.GUARD_BREAK,"terminal",s,RigAugmenterTest.anchors(s,t,Map.of("root","root","a","a"),Set.of()),List.of(new Required("mid","bend")));
        assertEquals(RigAugmenter.Status.PENDING,augmentTerminal(t,List.of(req)).status());
    }
    @Test void terminalDisconnectedNeighborBoundsAreNotOneSolid(){
        var raw=terminalBox(true,false,false);
        var c=new SnapshotCapture("fixture","separate-components",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        for(var j:raw.rig().joints())c.joint(j.id(),j.name(),j.parentId().orElse(null),raw.rig().modelBind().get(j.id()),E);
        c.joint("other","other","root",AffineTransform.IDENTITY,E);
        var m=raw.mesh().value().orElseThrow();
        for(var f:m.faces())face(c,f.ownerJoint().value().orElseThrow(),f.indices().stream().map(i->m.vertices().get(i).position()).toList(),1);
        for(double y:List.of(-2.0,2.0))
            face(c,"other",List.of(new Vec3(1,y,-.1),new Vec3(2,y,-.1),new Vec3(2,y,.1),new Vec3(1,y,.1)),2);
        var observed=TerminalGeometry.inspect(c.finish(),"a");
        assertTrue(observed.independent(),observed.reason());
    }
}

