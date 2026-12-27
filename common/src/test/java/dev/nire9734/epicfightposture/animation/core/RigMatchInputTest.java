package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.EndermanModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RigMatchInputTest {
    static final Evidence E=new Evidence(Evidence.Origin.AUTHORED,"test","actual Minecraft baked model input");
    static ModelSnapshot spider(){
        return ModelPartSnapshotAdapter.capture(SpiderModel.createSpiderBodyLayer().bakeRoot(),
                "minecraft:spider",Evidence.Observation.present("adult",E),0);
    }
    static ModelSnapshot biped(){
        return ModelPartSnapshotAdapter.capture(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE,0),64,64).bakeRoot(),
                "minecraft:biped-base",Evidence.Observation.present("base",E),0);
    }
    static ModelSnapshot enderman(){
        return ModelPartSnapshotAdapter.capture(EndermanModel.createBodyLayer().bakeRoot(),
                "minecraft:enderman",Evidence.Observation.present("adult",E),0);
    }
    @Test void actualSpiderIndependentBakesSelfComparison(){
        var a=spider();var b=spider();var before=SnapshotFingerprint.of(a);
        var result=RigMatcher.compare(a,b);
        assertTrue(result.exactRig());assertEquals(a.rig().joints().size(),result.mapping().size());
        assertEquals(RigMatch.ScaleKind.MESH_AABB,result.scale().kind());
        assertEquals(1,result.total().orElseThrow(),1e-10);
        assertEquals(before,SnapshotFingerprint.of(a));assertEquals(result,RigMatcher.compare(a,b));
    }
    @Test void actualEndermanAndBipedAreIndependentInputs(){
        var a=enderman();var b=biped();var fa=SnapshotFingerprint.of(a);var fb=SnapshotFingerprint.of(b);
        var m=RigMatcher.compare(a,b);
        assertNotEquals(fa.rig(),fb.rig());assertFalse(m.exactRig());assertEquals(RigMatch.ScaleKind.MESH_AABB,m.scale().kind());
        assertTrue(m.mapping().stream().anyMatch(RigMatch.Pair::root));
        assertEquals(m,RigMatcher.compare(a,b));assertEquals(fa,SnapshotFingerprint.of(a));assertEquals(fb,SnapshotFingerprint.of(b));
        // An unresolved authored accessory or joint is not a fabricated full score.
        if(m.sourceNodes().stream().anyMatch(n->n.state()==RigMatch.State.AMBIGUOUS||n.state()==RigMatch.State.UNKNOWN)
                ||m.targetNodes().stream().anyMatch(n->n.state()==RigMatch.State.AMBIGUOUS||n.state()==RigMatch.State.UNKNOWN))
            assertTrue(m.total().isEmpty());
    }
    @Test void actualSpiderAndBipedNoHumanFilter(){
        var a=spider();var b=biped();var m=RigMatcher.compare(a,b);
        assertFalse(m.exactRig());assertEquals(RigMatch.ScaleKind.MESH_AABB,m.scale().kind());
        assertTrue(m.mapping().stream().anyMatch(RigMatch.Pair::root));
        assertEquals(a.rig().joints().size(),m.sourceNodes().size());
        assertEquals(b.rig().joints().size(),m.targetNodes().size());
        assertEquals(m,RigMatcher.compare(a,b));
    }
}
