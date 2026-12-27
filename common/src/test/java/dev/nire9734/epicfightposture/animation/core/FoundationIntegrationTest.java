package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.*;
import static dev.nire9734.epicfightposture.animation.core.CommonActionPlanner.*;
import static dev.nire9734.epicfightposture.animation.core.CommonActionPlannerTest.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatcherTest.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;
import static dev.nire9734.epicfightposture.animation.core.FoundationDiagnostics.Section;
import static dev.nire9734.epicfightposture.animation.core.FoundationDiagnostics.State;
import dev.nire9734.epicfightposture.animation.core.FoundationDiagnostics.Inspection;

class FoundationIntegrationTest {
    static Inspection inspect(ModelSnapshot t,List<Asset> assets,List<Choice> cs,Budget b,int limit){
        return CommonActionPlanner.inspect(new ActionAssetIndex(1,assets,cs,List.of(),true),t,policy(cs),b,limit);
    }
    static Inspection standard(ModelSnapshot t,List<Choice> cs){return inspect(t,assets(t),cs,Budget.defaults(),512);}
    static List<String> digests(Composition c){
        return Arrays.stream(Action.values()).map(a->ClipRetargeter.digest(c.motions().get(a).clip().clip().orElseThrow())).toList();
    }
    static void atomic(Inspection x,Status status,Section section){
        assertEquals(status,x.result().status(),x.result().failures().toString());assertTrue(x.result().composition().isEmpty());
        assertEquals(status,x.report().status());assertEquals(x.result().failures(),x.report().failures());
        assertTrue(x.report().details().stream().anyMatch(e->e.section()==section));
    }
    static void shared(Composition c){
        assertEquals(3,c.motions().size());Rig r=c.rig().rig().orElseThrow();Mesh m=c.mesh().mesh().orElseThrow();
        assertSame(r,m.rig());for(var a:Action.values())assertSame(r,c.motions().get(a).clip().clip().orElseThrow().rig());
    }
    static List<String> inputDigests(List<Asset> assets){
        return assets.stream().map(a->a.canonical().map(c->SnapshotFingerprint.of(c.model()).instance()+":"+c.clipFingerprint()).orElse("UNKNOWN")).sorted().toList();
    }
    @Test void exactPipelineDeterministicAcrossOrderingAndTraceModes(){
        var t=MeshSkinnerTest.box(0,2);var before=SnapshotFingerprint.of(t);var as=new ArrayList<>(assets(t));var cs=new ArrayList<>(choices());
        var sourceBefore=inputDigests(as);var first=inspect(t,as,cs,Budget.defaults(),512);
        var a=success(first.result());shared(a);Collections.reverse(as);Collections.reverse(cs);
        var second=inspect(t,as,cs,Budget.defaults(),512);var b=success(second.result());
        assertEquals(first.report(),second.report());assertEquals(digests(a),digests(b));
        var plain=search(new ActionAssetIndex(1,as,cs,List.of(),true),t,policy(cs),Budget.defaults());
        assertEquals(digests(a),digests(success(plain)));assertEquals(plain.vertexSamples(),first.result().vertexSamples());
        assertEquals(before,SnapshotFingerprint.of(t));assertEquals(sourceBefore,inputDigests(as));
        assertEquals(EnumSet.allOf(Section.class),EnumSet.copyOf(first.report().details().stream().map(FoundationDiagnostics.Entry::section).toList()));
        System.out.println("F9_NUMERIC exact combinations="+first.result().combinations()+" vertexSamples="+first.result().vertexSamples()+" bind="+a.mesh().metrics().orElseThrow().maxBindPositionError()+" traceEntries="+first.report().details().size());
    }
    @Test void distinctSourceRigsAndConflictBacktracking(){
        var t=MeshSkinnerTest.box(0,2);var s1=model("one",j("a",null,0,0,0),j("b","a",3,0,0),j("side","a",0,1,1));
        var s2=model("two",j("a",null,0,0,0),j("b","a",4,0,0),j("side","a",0,2,2));
        var cs=List.of(choice("0bad",Action.GUARD_BREAK,"victim","b","shared"),choice("g",Action.GUARD_BREAK,"victim","a","shared"),
                choice("e",Action.EXECUTION,"one","a","shared"),choice("a",Action.ASSASSINATION,"two","a","shared"));
        var as=new ArrayList<>(assets(t));as.add(asset("one",s1,"a"));as.add(asset("two",s2,"a"));
        var x=inspect(t,as,cs,Budget.defaults(),512);var c=success(x.result());shared(c);
        assertEquals(2,x.result().combinations());assertEquals(k("g"),c.motions().get(Action.GUARD_BREAK).choice().key());
        assertFalse(c.motions().get(Action.EXECUTION).match().exactRig());assertFalse(c.motions().get(Action.ASSASSINATION).match().exactRig());
        assertTrue(x.report().details().stream().anyMatch(e->e.section()==Section.AUGMENT&&e.attempt()==1&&"CONFLICT".equals(e.fields().get("outcome"))));
        assertTrue(x.report().details().stream().anyMatch(e->e.section()==Section.AUGMENT&&e.attempt()==2&&e.state()==State.PASS));
        System.out.println("F9_NUMERIC conflict combinations="+x.result().combinations()+" vertexSamples="+x.result().vertexSamples()+" failures="+x.result().failures().size());
    }
    @Test void certifiedSyntheticAnchorsBridgeAllThreeClipsToOneVirtualMesh(){
        // Explicit fixture anchors, not automatically inferred F3 correspondence or real assets.
        var t=MeshSkinnerTest.box(0,2);var s=RigAugmenterTest.source(.5);var before=SnapshotFingerprint.of(t);var sourceBefore=SnapshotFingerprint.of(s);
        var requests=Arrays.stream(Action.values()).map(a->RigAugmenterTest.demand(a,s,t,"bend")).toList();
        var aug=RigAugmenter.augment(t,requests);assertEquals(RigAugmenter.Status.SUCCESS,aug.status(),aug.reason());
        assertEquals(1,aug.virtuals().size());assertEquals(3,aug.bindings().size());
        var mesh=MeshSkinner.build(t,aug);assertEquals(MeshSkinner.Status.SUCCESS,mesh.status(),mesh.reason());
        var m=mesh.mesh().orElseThrow();var rig=aug.rig().orElseThrow();assertSame(rig,m.rig());
        int probes=0;double max=0;var output=new HashSet<String>();
        for(var req:requests){
            var p=PoseRetargeter.prepare(req,aug,Set.of());assertEquals(PoseRetargeter.Status.SUCCESS,p.status(),p.reason());
            var original=new PoseClip(s.rig(),req.action().name(),PoseClip.Convention.BIND_POST_DELTA,PoseClip.Missing.BIND,
                    PoseClipTest.time(1,new PoseClip.Event(.137,req.action().name(),"fixture")),
                    Map.of("mid",new PoseClip.Track(List.of(new PoseClip.Key(0,PoseClipTest.rot(0),PoseClip.Interpolation.SLERP),
                            new PoseClip.Key(1,PoseClipTest.rot(.35+.15*req.action().ordinal()),PoseClip.Interpolation.SLERP)))));
            String digest=ClipRetargeter.digest(original);var generated=ClipRetargeter.generate(original,p.plan().orElseThrow(),ClipRetargeter.Options.defaults(60));
            assertEquals(ClipRetargeter.Status.SUCCESS,generated.status(),generated.reason());var c=generated.clip().orElseThrow();
            assertSame(rig,c.rig());assertEquals(original.time(),c.time());assertEquals(digest,ClipRetargeter.digest(original));
            output.add(ClipRetargeter.digest(c));double motion=0;
            List<Double> times=new ArrayList<>(c.keyTimes());for(int i=0;i<times.size();i++){
                double time=times.get(i);motion=Math.max(motion,CpuSkinner.deform(m,c.sample(time,PoseClip.Side.RIGHT)).maxDisplacement());probes++;
                if(i>0){motion=Math.max(motion,CpuSkinner.deform(m,c.sample((time+times.get(i-1))*.5,PoseClip.Side.RIGHT)).maxDisplacement());probes++;}
            }
            assertTrue(motion>0);max=Math.max(max,motion);
        }
        assertEquals(3,output.size());assertEquals(before,SnapshotFingerprint.of(t));assertEquals(sourceBefore,SnapshotFingerprint.of(s));
        assertEquals(0,mesh.metrics().orElseThrow().maxBindPositionError(),1e-9);
        System.out.println("F9_NUMERIC explicit synthetic anchors virtuals="+aug.virtuals().size()+" bindings="+aug.bindings().size()+" vertices="+m.vertices().size()+" splitFaces="+mesh.metrics().orElseThrow().splitFaces()+" probes="+probes+" vertexSamples="+(probes*m.vertices().size())+" maxDisplacement="+max);
    }
    @Test void automaticMissingAnchorRemainsPending(){
        var t=MeshSkinnerTest.box(0,2);var s=RigAugmenterTest.source(.5);var cs=new ArrayList<>(choices());
        cs.set(0,choice("g",Action.GUARD_BREAK,"missing-chain","mid","bend"));var as=new ArrayList<>(assets(t));as.add(asset("missing-chain",s,"mid"));
        var x=inspect(t,as,cs,Budget.defaults(),512);atomic(x,Status.PENDING,Section.AUGMENT);
        assertTrue(x.result().failures().stream().anyMatch(f->f.reason().contains("anchor")));
        System.out.println("F9_NEGATIVE automatic missing anchor "+x.result().failures());
    }
    @Test void missingAndUnknownContractRemainDistinct(){
        var t=MeshSkinnerTest.box(0,2);var missing=standard(t,choices().subList(0,2));atomic(missing,Status.PENDING,Section.ASSET);
        assertTrue(missing.result().failures().stream().anyMatch(f->f.stage().equals("SELECTION")));
        var cs=new ArrayList<>(choices());var c=cs.remove(2);var fs=facts();fs.remove(Fact.DEATH);
        cs.add(new Choice(c.key(),c.action(),c.victim(),c.actor(),c.role(),fs,c.timing(),c.required(),c.passiveSource()));
        var x=standard(t,cs);atomic(x,Status.PENDING,Section.ASSET);
        assertTrue(x.report().details().stream().anyMatch(e->e.state()==State.UNKNOWN&&e.fields().getOrDefault("missing","").contains("DEATH")));
        assertTrue(x.result().failures().stream().anyMatch(f->f.stage().equals("CONTRACT")));
    }
    @Test void invalidGeometryAndWeightRejectedAtOwningBoundary(){
        var t=MeshSkinnerTest.box(0,2);var raw=t.mesh().value().orElseThrow();var f=raw.faces().get(0);var fs=new ArrayList<>(raw.faces());
        fs.set(0,new Mesh.Face(List.of(0,0,1),f.ownerJoint(),f.material(),f.textureLayer(),E));var bad=MeshSkinnerTest.withMesh(t,raw.vertices(),fs);
        var x=standard(bad,choices());atomic(x,Status.REJECTED,Section.MESH);
        assertTrue(x.result().failures().stream().anyMatch(r->r.stage().equals("MESH")));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,List.of(new Mesh.Influence("a",.2)),E));
        assertThrows(IllegalArgumentException.class,()->new Mesh.Influence("a",Double.NaN));
        System.out.println("F9_NEGATIVE degenerate geometry "+x.result().failures());
    }
    @Test void unknownSkinAndUncertainClipNeverBecomeSuccess(){
        var t=MeshSkinnerTest.box(0,2);var raw=t.mesh().value().orElseThrow();var vs=new ArrayList<>(raw.vertices());var v=vs.get(0);
        vs.set(0,new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),new Mesh.Skin(Mesh.Skin.Kind.UNKNOWN,List.of(),E),E));
        atomic(standard(MeshSkinnerTest.withMesh(t,vs,raw.faces()),choices()),Status.PENDING,Section.MESH);
        var c=PoseClipTest.clip(t.rig(),"a",PoseClip.Interpolation.UNKNOWN);var as=List.of(
                new Asset(k("victim"),Optional.empty(),Optional.empty(),Optional.of(new Canonical(t,c)),"fixture"),asset("actor",t,"a"));
        atomic(inspect(t,as,choices(),Budget.defaults(),512),Status.PENDING,Section.ASSET);
        assertThrows(IllegalArgumentException.class,()->new PoseClip.Key(Double.NaN,PoseClipTest.rot(0),PoseClip.Interpolation.SLERP));
        assertThrows(IllegalArgumentException.class,()->PoseClipTest.time(1,new PoseClip.Event(2,"outside","fixture")));
    }
    @Test void clipNumericFailureIsAtomicAfterMesh(){
        var t=MeshSkinnerTest.box(0,2);var c=new PoseClip(t.rig(),"bad-scale",PoseClip.Convention.BIND_POST_DELTA,PoseClip.Missing.BIND,PoseClipTest.time(1),
                Map.of("a",new PoseClip.Track(List.of(new PoseClip.Key(0,Trs.IDENTITY,PoseClip.Interpolation.SLERP),
                        new PoseClip.Key(1,new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(2,2,2)),PoseClip.Interpolation.SLERP)))));
        var as=List.of(new Asset(k("victim"),Optional.empty(),Optional.empty(),Optional.of(new Canonical(t,c)),"fixture"),asset("actor",t,"a"));
        var x=inspect(t,as,choices(),Budget.defaults(),512);
        assertNotEquals(Status.TECHNICAL_SUCCESS,x.result().status());assertTrue(x.result().composition().isEmpty());
        assertTrue(x.report().details().stream().anyMatch(e->e.section()==Section.MESH&&e.stage().equals("BUILD")&&e.state()==State.PASS));
        assertTrue(x.result().failures().stream().anyMatch(f->f.stage().endsWith("/CLIP")));
        System.out.println("F9_NEGATIVE clip scale "+x.result().status()+" "+x.result().failures());
    }
    @Test void separateSearchClipValueAndCpuBudgets(){
        var t=MeshSkinnerTest.box(0,2);var cs=new ArrayList<>(choices());cs.add(choice("0bad",Action.GUARD_BREAK,"victim","b","shared"));
        var def=ClipRetargeter.Options.defaults(60);
        for(var b:List.of(new Budget(1,10,1000000,def),new Budget(10,1,1000000,def),
                new Budget(10,10,1000000,new ClipRetargeter.Options(60,2,1000000)),
                new Budget(10,10,1000000,new ClipRetargeter.Options(60,20000,1)),new Budget(10,10,1,def))){
            var x=inspect(t,assets(t),cs,b,512);atomic(x,Status.BUDGET,Section.BUDGET);
            assertTrue(x.report().details().stream().anyMatch(e->e.section()==Section.BUDGET&&e.state()==State.BUDGET));
            System.out.println("F9_NEGATIVE budget "+x.result().failures().get(x.result().failures().size()-1).stage());
        }
    }
    @Test void generationAndNativeProtectionHaveNoComposition(){
        var t=MeshSkinnerTest.box(0,2);var i=index(t,choices());var p=policy(choices());var cat=new Catalog();cat.publish(i);
        var old=CommonActionPlanner.inspect(i,t,p,Budget.defaults(),512);success(old.result());assertTrue(cat.isCurrent(old.result()));
        var next=new ActionAssetIndex(2,assets(t),choices(),List.of(),true);cat.publish(next);assertFalse(cat.isCurrent(old.result()));
        atomic(CommonActionPlanner.inspect(next,t,p,Budget.defaults(),512),Status.PENDING,Section.GENERATION);
        var protectedResult=CommonActionPlanner.inspect(next,t,new Policy(2,true,Map.of()),Budget.defaults(),512);
        atomic(protectedResult,Status.PROTECTED,Section.ADMISSION);assertEquals(0,protectedResult.result().combinations());
        assertFalse(protectedResult.report().details().stream().anyMatch(e->e.section()==Section.MATCH));
    }
    @Test void summaryOnlyAndBoundedDetailsNeverChangeResult(){
        var t=MeshSkinnerTest.box(0,2);var full=standard(t,choices());
        for(int limit:new int[]{0,2}){
            var x=inspect(t,assets(t),choices(),Budget.defaults(),limit);
            assertEquals(digests(success(full.result())),digests(success(x.result())));
            assertEquals(limit,x.report().details().size());assertEquals(full.report().details().size()-limit,x.report().omitted());
            assertEquals(full.report().status(),x.report().status());assertEquals(full.report().failures(),x.report().failures());
            assertThrows(UnsupportedOperationException.class,()->x.report().details().clear());
        }
        System.out.println("F9_DIAGNOSTIC schema="+full.report().schema()+" summaryStatus="+full.report().status()+" sample="+full.report().details().stream().filter(e->e.section()==Section.MESH&&e.stage().equals("BUILD")).findFirst().orElseThrow());
    }
}
