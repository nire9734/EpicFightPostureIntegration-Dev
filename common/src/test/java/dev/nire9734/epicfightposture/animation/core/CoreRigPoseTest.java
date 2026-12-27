package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.CoreMathTest.*;

class CoreRigPoseTest {
    static final Evidence AUTH=new Evidence(Evidence.Origin.AUTHORED,"fixture","synthetic authored data");
    static final Evidence UNKNOWN=new Evidence(Evidence.Origin.UNKNOWN,"fixture","not available");
    static Rig.Joint joint(String id,String name,String parent,Vec3 offset) {
        return new Rig.Joint(id,name,Optional.ofNullable(parent),Rig.Role.UNKNOWN,AffineTransform.translation(offset),
                Evidence.Observation.unknown(UNKNOWN),AUTH);
    }
    static Rig fixture() {
        // Children before parents, repeated names, asymmetry, zero-length auxiliary, two independent roots.
        return new Rig(List.of(joint("right-12","branch","body",new Vec3(3,0,0)),
                joint("aux","branch","right-12",Vec3.ZERO),
                joint("body","arbitrary",null,new Vec3(0,2,0)),
                joint("left-7","branch","body",new Vec3(-1,0,0)),
                joint("separate","decoration",null,new Vec3(7,3,2))));
    }
    @Test void forestAndSiblingOrderDoNotRequireBipedOrUniqueNames() {
        Rig rig=fixture();
        assertEquals(List.of("body","separate"),rig.roots());
        assertEquals(List.of("right-12","left-7"),rig.children().get("body"));
        assertEquals(List.of("body","separate","right-12","left-7","aux"),rig.parentFirst());
        assertEquals("branch",rig.byId().get("right-12").name());
        assertEquals("branch",rig.byId().get("left-7").name());
        vector(new Vec3(3,2,0),rig.modelBind().get("right-12").translation());
        vector(new Vec3(-1,2,0),rig.modelBind().get("left-7").translation());
        matrix(rig.modelBind().get("right-12"),rig.modelBind().get("aux"));
    }
    @Test void rootsAndAuthoredPivotRemainExplicit() {
        Vec3 pivot=new Vec3(0.2,0.3,0.4);
        Rig.Joint root=new Rig.Joint("r","",Optional.empty(),Rig.Role.MANAGEMENT_ROOT,AffineTransform.IDENTITY,
                Evidence.Observation.present(pivot,AUTH),AUTH);
        Rig.Joint component=new Rig.Joint("part","",Optional.empty(),Rig.Role.COMPONENT_ROOT,AffineTransform.IDENTITY,
                Evidence.Observation.absent(AUTH),AUTH);
        Rig rig=new Rig(List.of(root,component));
        assertEquals(Rig.Role.MANAGEMENT_ROOT,rig.byId().get("r").role());
        assertEquals(pivot,rig.byId().get("r").pivot().value().orElseThrow());
        assertEquals(Evidence.Observation.State.ABSENT,rig.byId().get("part").pivot().state());
        // A real component root can retain that role even below a management root.
        Rig.Joint managedComponent=new Rig.Joint("part","",Optional.of("r"),Rig.Role.COMPONENT_ROOT,
                AffineTransform.IDENTITY,component.pivot(),AUTH);
        Rig managed=new Rig(List.of(root,managedComponent));
        assertEquals(List.of("r"),managed.roots());
        assertEquals(Rig.Role.COMPONENT_ROOT,managed.byId().get("part").role());
    }
    @Test void bindPoseAndInverseBindAreIdentitySkinTransforms() {
        Rig rig=fixture();
        Pose bind=Pose.bind(rig);
        for(String id:rig.byId().keySet()) {
            matrix(rig.modelBind().get(id),bind.model().get(id));
            matrix(AffineTransform.IDENTITY,bind.model().get(id).multiply(rig.inverseModelBind().get(id)));
        }
    }
    @Test void poseParentMotionAndModelToLocalRoundTrip() {
        Rig rig=fixture();
        Map<String,AffineTransform> locals=new LinkedHashMap<>(Pose.bind(rig).local());
        locals.put("body",new Trs(new Vec3(0,2,0),Quaternion.axisAngle(new Vec3(0,0,1),Math.PI/2),Vec3.ONE).matrix());
        Pose posed=new Pose(rig,locals);
        vector(new Vec3(0,5,0),posed.model().get("right-12").translation());
        vector(new Vec3(0,1,0),posed.model().get("left-7").translation());
        vector(new Vec3(7,3,2),posed.model().get("separate").translation());
        Pose restored=Pose.fromModel(rig,posed.model());
        for(String id:locals.keySet()) matrix(locals.get(id),restored.local().get(id));
        vector(new Vec3(3,2,0),rig.modelBind().get("right-12").translation());
    }
    @Test void nonUniformParentCreatesValidAffineGlobalShear() {
        Rig.Joint p=new Rig.Joint("p","p",Optional.empty(),Rig.Role.UNKNOWN,
                new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(2,3,4)).matrix(),Evidence.Observation.unknown(UNKNOWN),AUTH);
        Rig.Joint c=new Rig.Joint("c","c",Optional.of("p"),Rig.Role.JOINT,
                new Trs(new Vec3(1,2,3),Quaternion.axisAngle(new Vec3(0,0,1),0.8),Vec3.ONE).matrix(),
                Evidence.Observation.unknown(UNKNOWN),AUTH);
        Rig rig=new Rig(List.of(p,c));
        matrix(p.localBind().multiply(c.localBind()),rig.modelBind().get("c"));
        assertThrows(IllegalArgumentException.class,()->Trs.fromMatrix(rig.modelBind().get("c")));
        matrix(c.localBind(),Pose.fromModel(rig,rig.modelBind()).local().get("c"));
    }
    @Test void rejectsDuplicateMissingParentAndSelfParent() {
        assertThrows(IllegalArgumentException.class,()->new Rig(List.of()));
        assertThrows(IllegalArgumentException.class,()->new Rig(List.of(joint("a","x",null,Vec3.ZERO),joint("a","y",null,Vec3.ZERO))));
        assertThrows(IllegalArgumentException.class,()->new Rig(List.of(joint("b","x","a",Vec3.ZERO))));
        assertThrows(IllegalArgumentException.class,()->joint("a","x","a",Vec3.ZERO));
        assertThrows(IllegalArgumentException.class,()->joint(" ","x",null,Vec3.ZERO));
    }
    @Test void rejectsDisconnectedCycleEvenWithValidRoot() {
        assertThrows(IllegalArgumentException.class,()->new Rig(List.of(joint("r","r",null,Vec3.ZERO),
                joint("a","x","b",Vec3.ZERO),joint("b","x","a",Vec3.ZERO))));
        assertThrows(IllegalArgumentException.class,()->new Rig(List.of(joint("a","x","b",Vec3.ZERO),joint("b","x","a",Vec3.ZERO))));
    }
    @Test void singularBindAndPoseAndIncompletePoseAreRejected() {
        AffineTransform bad=new AffineTransform(0,0,0,0,0,1,0,0,0,0,1,0);
        assertThrows(IllegalArgumentException.class,()->new Rig.Joint("x","x",Optional.empty(),Rig.Role.UNKNOWN,bad,
                Evidence.Observation.unknown(UNKNOWN),AUTH));
        Rig rig=fixture();
        Map<String,AffineTransform> input=new LinkedHashMap<>(Pose.bind(rig).local());
        input.remove("aux");
        assertThrows(IllegalArgumentException.class,()->new Pose(rig,input));
        input.put("aux",bad);
        assertThrows(IllegalArgumentException.class,()->new Pose(rig,input));
        input.put("aux",AffineTransform.IDENTITY);
        input.put("foreign",AffineTransform.IDENTITY);
        assertThrows(IllegalArgumentException.class,()->new Pose(rig,input));
        assertThrows(IllegalArgumentException.class,()->Pose.fromModel(rig,input));
    }
    @Test void copiesInputsAndExposesOnlyImmutableViews() {
        List<Rig.Joint> input=new ArrayList<>(fixture().joints());
        Rig rig=new Rig(input); input.clear();
        assertEquals(5,rig.joints().size());
        assertThrows(UnsupportedOperationException.class,()->rig.joints().clear());
        assertThrows(UnsupportedOperationException.class,()->rig.byId().clear());
        assertThrows(UnsupportedOperationException.class,()->rig.children().get("body").clear());
        assertThrows(UnsupportedOperationException.class,()->rig.inverseModelBind().clear());
        Map<String,AffineTransform> local=new LinkedHashMap<>(Pose.bind(rig).local());
        Pose pose=new Pose(rig,local); local.clear();
        assertEquals(5,pose.local().size());
        assertThrows(UnsupportedOperationException.class,()->pose.local().clear());
        assertThrows(UnsupportedOperationException.class,()->pose.model().clear());
    }
    @Test void longHierarchyUsesIterationRatherThanRecursion() {
        List<Rig.Joint> joints=new ArrayList<>();
        for(int i=0;i<2000;i++) joints.add(joint("n"+i,"same",i==0?null:"n"+(i-1),new Vec3(1,0,0)));
        Collections.reverse(joints);
        Rig rig=new Rig(joints);
        vector(new Vec3(2000,0,0),rig.modelBind().get("n1999").translation());
    }
}
