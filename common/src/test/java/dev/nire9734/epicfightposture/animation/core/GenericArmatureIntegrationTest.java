package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter;
import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter.Owner;
import dev.nire9734.epicfightposture.compat.humanoid.client.GenericModelPreparation;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.EndermanModel;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.model.geom.PartPose;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GenericArmatureIntegrationTest {
    private static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"test","baked fixture");
    private static ModelSnapshot spider(long gen){
        return GenericModelPreparation.captureModel(new SpiderModel<>(SpiderModel.createSpiderBodyLayer().bakeRoot()),"test:spider",gen);
    }
    private static void verify(String name,ModelSnapshot s){
        var original=SnapshotFingerprint.of(s);
        // All actual baked ModelPart corners carry mapped UVs, not inferred float order.
        assertTrue(s.mesh().value().orElseThrow().vertices().stream().allMatch(v->v.uvSets().value().isPresent()));
        var b=GenericArmatureAdapter.create("test:"+name,s);
        assertEquals(s.rig().joints().size()+1,b.armature().getJointNumber());
        assertEquals("Root",b.armature().rootJoint.getName());
        assertEquals(s.rig().joints().size(),b.bindings().size());
        var copy=b.armature().deepCopy();
        assertNotSame(copy,b.armature());assertNotSame(copy.rootJoint,b.armature().rootJoint);
        assertEquals(b.armature().getJointNumber(),copy.getJointNumber());
        assertTrue(b.maxBindError()<2e-5);assertTrue(b.maxInverseError()<2e-5);
        assertEquals(original,SnapshotFingerprint.of(s));
        System.out.println("I1_ACTUAL "+name+" source="+s.rig().joints().size()+" ef="+b.armature().getJointNumber()
                +" vertices="+s.mesh().value().orElseThrow().vertices().size()+" bind="+b.maxBindError()+" inverse="+b.maxInverseError());
    }
    @Test void actualSpider(){verify("spider",spider(1));}
    @Test void actualEnderman(){verify("enderman",GenericModelPreparation.captureModel(
            new EndermanModel<>(EndermanModel.createBodyLayer().bakeRoot()),"test:enderman",1));}
    @Test void actualIronGolem(){verify("golem",GenericModelPreparation.captureModel(
            new IronGolemModel<>(IronGolemModel.createBodyLayer().bakeRoot()),"test:golem",1));}
    @Test void actualHumanoid(){verify("humanoid",GenericModelPreparation.captureModel(
            new HumanoidModel<>(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE,0),64,64).bakeRoot()),"test:humanoid",1));}
    @Test void asymmetricPoseAndNativeRead(){
        var s=spider(1);var b=GenericArmatureAdapter.create("test:asym",s);
        var local=new LinkedHashMap<>(Pose.bind(s.rig()).local());String id=s.rig().parentFirst().get(3);
        local.put(id,local.get(id).multiply(new Trs(new Vec3(.1,0,0),Quaternion.axisAngle(new Vec3(0,0,1),.7),Vec3.ONE).matrix()));
        var pose=new Pose(s.rig(),local);var nativePose=GenericArmatureAdapter.nativePose(b,pose);
        assertEquals(s.rig().joints().size(),nativePose.getJointTransformData().size());
        var capture=GenericArmatureAdapter.captureNative(b.armature(),"test:native",1);
        assertEquals(b.armature().getJointNumber(),capture.rig().joints().size());
        assertTrue(capture.mesh().value().isEmpty());
        assertEquals(b.armature().getJointNumber(),b.armature().deepCopy().getJointNumber());
        // Observed runtime inverse row is affine to one float ULP, unlike a projective matrix.
        // Use the real EF origin matrix: capture must not mutate it or bypass residual validation.
        var inverse=b.armature().searchJointById(1).getToOrigin();
        float originalW=inverse.m33,originalTx=inverse.m30,originalPerspective=inverse.m03;
        try {
            inverse.m33=0.99999994f;
            assertEquals(SnapshotFingerprint.of(capture).rig(),
                    SnapshotFingerprint.of(GenericArmatureAdapter.captureNative(b.armature(),"test:native",1)).rig());
            assertEquals(0.99999994f,inverse.m33);
            assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.read(inverse));
            inverse.m33=.99f;
            assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.captureNative(b.armature(),"test:native",1));
            inverse.m33=0.99999994f; inverse.m03=Float.MIN_VALUE;
            assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.captureNative(b.armature(),"test:native",1));
            inverse.m03=originalPerspective; inverse.m30=originalTx+1;
            assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.captureNative(b.armature(),"test:native",1));
            inverse.m30=originalTx; inverse.m33=Float.NaN;
            assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.captureNative(b.armature(),"test:native",1));
        }finally{inverse.m33=originalW;inverse.m30=originalTx;inverse.m03=originalPerspective;}
    }
    @Test void generationAndProtection(){
        long g=GenericModelPreparation.begin();
        var e=GenericModelPreparation.observe("test:spider",g,Owner.UNOWNED,GenericArmatureIntegrationTest::spider);
        assertEquals(GenericModelPreparation.State.PREPARED,e.state());
        var fp=e.fingerprint().orElseThrow();
        assertTrue(GenericModelPreparation.instantiate(e.id(),g,fp,Owner.UNOWNED).isPresent());
        for(var owner:List.of(Owner.PROTECTED,Owner.LEGACY_EFPI,Owner.UNKNOWN))
            assertTrue(GenericModelPreparation.instantiate(e.id(),g,fp,owner).isEmpty());
        long next=GenericModelPreparation.begin();
        assertTrue(GenericModelPreparation.instantiate(e.id(),g,fp,Owner.UNOWNED).isEmpty());
        assertEquals(GenericModelPreparation.State.PENDING,GenericModelPreparation.observe(e.id(),g,Owner.UNOWNED,GenericArmatureIntegrationTest::spider).state());
        var protect=GenericModelPreparation.observe(e.id(),next,Owner.PROTECTED,GenericArmatureIntegrationTest::spider);
        assertEquals(GenericModelPreparation.State.PROTECTED,protect.state());assertTrue(protect.snapshot().isPresent());
        assertTrue(protect.bindError().isEmpty());
        assertTrue(GenericModelPreparation.instantiate(e.id(),next,protect.fingerprint().orElseThrow(),Owner.UNOWNED).isEmpty());
    }
    @Test void unknownBindAndVirtualWithoutWitnessRejected(){
        for(var origin:List.of(Evidence.Origin.UNKNOWN,Evidence.Origin.VIRTUAL)){
            var evidence=new Evidence(origin,"test","unverified");
            var r=new Rig(List.of(new Rig.Joint("x","Root",Optional.empty(),Rig.Role.JOINT,AffineTransform.IDENTITY,
                    Evidence.Observation.unknown(evidence),evidence)));
            var s=new ModelSnapshot("test","test:unknown",Evidence.Observation.unknown(evidence),0,
                    Evidence.Observation.present(CoordinateFrame.CANONICAL,E),r,Evidence.Observation.unknown(evidence),evidence);
            assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.create("test:unknown",s));
        }
    }
    @Test void witnessedVirtualAndF5F6PoseBridge(){
        var target=MeshSkinnerTest.box(0,2);var source=RigAugmenterTest.source(.5);
        var request=RigAugmenterTest.demand(RigAugmenter.Action.GUARD_BREAK,source,target,"bend");
        var augmentation=RigAugmenter.augment(target,List.of(request));
        assertEquals(RigAugmenter.Status.SUCCESS,augmentation.status(),augmentation.reason());
        var built=GenericArmatureAdapter.create("test:virtual",target,augmentation);
        assertEquals(target.rig().joints().size()+2,built.armature().getJointNumber());
        assertTrue(built.bindings().containsKey(augmentation.virtuals().get(0).id()));
        var plan=PoseRetargeter.prepare(request,augmentation,Set.of()).plan().orElseThrow();
        var clip=PoseClipTest.generate(PoseClipTest.clip(source.rig(),"mid",PoseClip.Interpolation.SLERP),plan,60).clip().orElseThrow();
        var pose=clip.sample(.25,PoseClip.Side.RIGHT);
        assertNotNull(GenericArmatureAdapter.nativePose(built,pose));
        System.out.println("I1_ACTUAL synthetic_virtual joints="+built.armature().getJointNumber()+" bind="+built.maxBindError()+" inverse="+built.maxInverseError());
        var missing=RigAugmenterTest.run(source,RigAugmenterTest.target(false,0));
        assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.create("test:missing",target,missing));
    }
    @Test void rawCaptureBudgetAndUnresolvedRequests(){
        var c=new SnapshotCapture("test","budget",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        for(int i=0;i<512;i++)c.joint("j"+i,"joint",null,AffineTransform.IDENTITY,E);
        assertThrows(IllegalArgumentException.class,()->c.joint("overflow","joint",null,AffineTransform.IDENTITY,E));
        var target=c.finish();assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.create("test:too_many",target));
        var s=RigAugmenterTest.source(.5);var t=MeshSkinnerTest.box(0,2);
        var match=RigAugmenterTest.anchors(s,t,Map.of("a","a","b","b"),Set.of("mid"));
        var result=RigAugmenter.augment(t,List.of(new RigAugmenter.Request(RigAugmenter.Action.GUARD_BREAK,"ambiguous",s,match,
                List.of(new RigAugmenter.Required("mid","bend")))));
        assertNotEquals(RigAugmenter.Status.SUCCESS,result.status());
        assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.create("test:ambiguous",t,result));
    }
    @Test void asymmetricBakedForestAndInvalidMatrix() throws ReflectiveOperationException {
        var def=new MeshDefinition();def.getRoot().addOrReplaceChild("left",CubeListBuilder.create().texOffs(0,0).addBox(0,0,0,2,3,1),
                PartPose.offset(3,2,1));
        def.getRoot().addOrReplaceChild("right",CubeListBuilder.create().texOffs(0,0).addBox(0,0,0,4,5,2),
                PartPose.offset(-6,1,2));
        var root=LayerDefinition.create(def,32,32).bakeRoot();
        var s=dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter.captureParts(
                Map.of("left",root.getChild("left"),"right",root.getChild("right")),"test:forest",Evidence.Observation.present("base",E),1);
        verify("asymmetric_forest",s);
        var nativeMatrix=new yesman.epicfight.api.utils.math.OpenMatrix4f();nativeMatrix.m00=Float.NaN;
        assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.read(nativeMatrix));
        nativeMatrix.m00=1;nativeMatrix.m33=.99f;
        assertTrue(assertThrows(IllegalArgumentException.class,()->GenericArmatureAdapter.read(nativeMatrix)).getMessage().contains("0.99"));
        // Transformed classes may add fields of the same type. Select only the verified alias.
        var schema=Class.forName("dev.nire9734.epicfightposture.compat.humanoid.client.RawCubeGeometry");
        var mapped=schema.getDeclaredMethod("mapped",Class.class,String.class,String.class,java.util.function.Predicate.class);
        mapped.setAccessible(true);
        java.util.function.Predicate<Class<?>> lists=List.class::isAssignableFrom;
        for(var fixture:List.of(NamedFields.class,SrgFields.class)){
            var f=(java.lang.reflect.Field)mapped.invoke(null,fixture,"cubes","f_104212_",lists);
            assertEquals(fixture==NamedFields.class?"cubes":"f_104212_",f.getName());
        }
        assertInstanceOf(NoSuchFieldException.class,assertThrows(java.lang.reflect.InvocationTargetException.class,
                ()->mapped.invoke(null,AmbiguousFields.class,"cubes","f_104212_",lists)).getCause());
    }
    private static class NamedFields { List<?> cubes, injected; }
    private static class SrgFields { List<?> f_104212_, injected; }
    private static class AmbiguousFields { List<?> cubes, f_104212_; }
}
