package dev.nire9734.epicfightposture.animation.core;
import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ModelPartSnapshotInputTest {
    private static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"test","baked model input");
    @Test void actualVanillaSpiderModel() {
        var root=SpiderModel.createSpiderBodyLayer().bakeRoot();
        var a=ModelPartSnapshotAdapter.capture(root,"minecraft:spider",Evidence.Observation.present("adult",E),0);
        assertEquals(root.getAllParts().count(),(long)a.rig().joints().size());
        assertTrue(a.rig().joints().size()>=10);
        var mesh=a.mesh().value().orElseThrow();
        assertTrue(mesh.faces().size()>=48);
        assertTrue(mesh.vertices().stream().allMatch(v->v.skin().kind()==Mesh.Skin.Kind.RIGID));
        assertEquals(SnapshotFingerprint.of(a),SnapshotFingerprint.of(ModelPartSnapshotAdapter.capture(
                SpiderModel.createSpiderBodyLayer().bakeRoot(),"minecraft:spider",Evidence.Observation.present("adult",E),0)));
    }
    @Test void realBakedCubeAndEmptyChild() {
        var def=new MeshDefinition();
        var child=def.getRoot().addOrReplaceChild("asym",CubeListBuilder.create().texOffs(0,0).addBox(0,0,0,4,8,2),
                PartPose.offset(16,8,0));
        child.addOrReplaceChild("empty",CubeListBuilder.create(),PartPose.offset(2,0,0));
        var root=LayerDefinition.create(def,32,32).bakeRoot();
        var part=root.getChild("asym");part.x=99;part.visible=false;
        var m=ModelPartSnapshotAdapter.capture(root,"test:asym",Evidence.Observation.present("fixture",E),2);
        assertEquals(3,m.rig().joints().size());
        assertEquals(6,m.mesh().value().orElseThrow().faces().size());
        assertEquals(24,m.mesh().value().orElseThrow().vertices().size());
        assertTrue(m.mesh().value().orElseThrow().vertices().stream().allMatch(v->v.uvSets().value().isPresent()));
        assertEquals(new Vec3(-1,1,0),m.rig().modelBind().get("r0/4:asym").translation());
        assertEquals(99f,part.x);assertFalse(part.visible);
    }
}
