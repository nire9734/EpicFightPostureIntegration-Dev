package dev.nire9734.epicfightposture.animation.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SnapshotCaptureTest {
    private static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"fixture","source");
    private static final Evidence U=new Evidence(Evidence.Origin.UNKNOWN,"fixture","not supplied");
    private static SnapshotCapture capture(String variant,long generation,CoordinateFrame frame) {
        return new SnapshotCapture("fixture","model",Evidence.Observation.present(variant,E),generation,frame,E);
    }
    private static SnapshotCapture.Corner corner(Vec3 p) {
        return new SnapshotCapture.Corner(p,Evidence.Observation.present(new Vec3(0,0,1),E),
                Evidence.Observation.present(List.of(new Mesh.Uv(.2,.7)),E));
    }
    private static ModelSnapshot model(String variant,long generation,double offset,boolean reverse) {
        var c=capture(variant,generation,CoordinateFrame.CANONICAL);
        c.joint("r","same",null,AffineTransform.IDENTITY,E);
        c.joint("a","same","r",AffineTransform.translation(new Vec3(offset,1,0)),E);
        var corners=new ArrayList<>(List.of(corner(Vec3.ZERO),corner(new Vec3(offset,0,0)),corner(new Vec3(0,1,0))));
        if(reverse)Collections.reverse(corners);
        c.face("a",corners,Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E);
        return c.finish();
    }
    @Test void dimensionsAndBind() {
        var f=new CoordinateFrame(CoordinateFrame.Axis.NEG_X,CoordinateFrame.Axis.NEG_Y,CoordinateFrame.Axis.POS_Z,1.0/16,new Vec3(0,24,0));
        var c=capture("asymmetric",3,f);
        c.joint("root","",null,AffineTransform.translation(new Vec3(0,8,0)),E);
        c.joint("left","branch","root",AffineTransform.translation(new Vec3(32,12,0)),E);
        c.joint("right","branch","root",AffineTransform.translation(new Vec3(-16,4,0)),E);
        c.face("left",List.of(corner(new Vec3(32,12,0)),corner(new Vec3(48,12,0)),corner(new Vec3(32,28,0))),
                Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E);
        var m=c.finish();
        assertEquals(new Vec3(-2,.75,0),m.rig().modelBind().get("left").translation());
        assertEquals(new Vec3(1,1.25,0),m.rig().modelBind().get("right").translation());
        var mesh=m.mesh().value().orElseThrow();
        assertEquals(new Vec3(-3,.75,0),mesh.vertices().get(1).position());
        assertEquals("left",mesh.faces().get(0).ownerJoint().value().orElseThrow());
        assertEquals(Evidence.Origin.INFERRED,mesh.vertices().get(0).skin().evidence().origin());
        assertEquals(Evidence.Observation.State.UNKNOWN,mesh.faces().get(0).material().state());
    }
    @Test void handednessReversesFaceWithoutChangingVertices() {
        var c=capture("mirror",0,new CoordinateFrame(CoordinateFrame.Axis.NEG_X,CoordinateFrame.Axis.POS_Y,CoordinateFrame.Axis.POS_Z,1,Vec3.ZERO));
        c.joint("r","",null,AffineTransform.IDENTITY,E);
        c.face("r",List.of(corner(Vec3.ZERO),corner(new Vec3(1,0,0)),corner(new Vec3(0,1,0))),Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E);
        assertEquals(List.of(2,1,0),c.finish().mesh().value().orElseThrow().faces().get(0).indices());
    }
    @Test void duplicateAndMissingParentRejected() {
        var c=capture("v",0,CoordinateFrame.CANONICAL);
        assertThrows(IllegalArgumentException.class,()->c.joint("a","a","missing",AffineTransform.IDENTITY,E));
        c.joint("a","a",null,AffineTransform.IDENTITY,E);
        assertThrows(IllegalArgumentException.class,()->c.joint("a","b",null,AffineTransform.IDENTITY,E));
        c.finish();assertThrows(IllegalStateException.class,c::finish);
    }
    @Test void stableIndependentInstances() { assertEquals(SnapshotFingerprint.of(model("v",7,2,false)),SnapshotFingerprint.of(model("v",7,2,false))); }
    @Test void generationAndVariantSeparation() {
        var a=SnapshotFingerprint.of(model("v",7,2,false));var b=SnapshotFingerprint.of(model("v",8,2,false));var c=SnapshotFingerprint.of(model("v2",7,2,false));
        assertEquals(a.model(),b.model());assertNotEquals(a.instance(),b.instance());
        assertEquals(a.rig(),c.rig());assertEquals(a.mesh(),c.mesh());assertNotEquals(a.model(),c.model());
    }
    @Test void geometryAndOrderDistinguished() {
        var a=SnapshotFingerprint.of(model("v",7,2,false));var b=SnapshotFingerprint.of(model("v",7,3,false));var c=SnapshotFingerprint.of(model("v",7,2,true));
        assertNotEquals(a.rig(),b.rig());assertNotEquals(a.mesh(),b.mesh());assertEquals(a.rig(),c.rig());assertNotEquals(a.mesh(),c.mesh());
    }
    @Test void emptyAndUnknownMeshDistinguished() {
        var c=capture("v",0,CoordinateFrame.CANONICAL);c.joint("r","",null,AffineTransform.IDENTITY,E);var s=c.finish();
        var unknown=new ModelSnapshot(s.provider(),s.modelId(),s.variant(),s.generation(),s.sourceFrame(),s.rig(),Evidence.Observation.unknown(U),s.evidence());
        assertNotEquals(SnapshotFingerprint.of(s).mesh(),SnapshotFingerprint.of(unknown).mesh());
    }
}
