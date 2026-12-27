package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatcherTest.*;

class RigAugmentInputTest {
    @Test void vanillaSpiderExistingRigRemainsIdentical(){
        var s=RigMatchInputTest.spider();var t=RigMatchInputTest.spider();var match=RigMatcher.compare(s,t);
        var demands=match.mapping().stream().map(p->new Required(p.sourceId(),p.sourceId())).toList();
        var r=augment(t,Arrays.stream(Action.values()).map(a->new Request(a,a.name(),s,match,demands)).toList());
        assertEquals(Status.SUCCESS,r.status(),r.reason());assertSame(t.rig(),r.rig().orElseThrow());assertTrue(r.virtuals().isEmpty());
        System.out.println("F4_ACTUAL vanilla spider unchanged="+t.rig().joints().size()+" bindings="+r.bindings().size());
    }
    @Test void actualBakedCubeGeometryWithSyntheticAnchors(){
        var def=new MeshDefinition();
        var limb=def.getRoot().addOrReplaceChild("limb",CubeListBuilder.create().texOffs(0,0).addBox(0,-2,-2,16,4,4),PartPose.ZERO);
        limb.addOrReplaceChild("end",CubeListBuilder.create(),PartPose.offset(16,0,0));
        var t=ModelPartSnapshotAdapter.capture(LayerDefinition.create(def,64,64).bakeRoot(),"test:segment",Evidence.Observation.absent(E),0);
        var s=RigAugmenterTest.source(.5);String a="r0/4:limb",b=a+"/3:end";
        var m=RigAugmenterTest.anchors(s,t,Map.of("a",a,"b",b),Set.of());
        var r=augment(t,List.of(new Request(Action.GUARD_BREAK,"fixture",s,m,List.of(new Required("mid","bend")))));
        assertEquals(Status.SUCCESS,r.status(),r.reason());var v=r.virtuals().get(0);
        assertEquals(-.5,v.position().x(),1e-8);assertEquals(1.5,v.position().y(),1e-8);assertEquals(6,v.faceIndices().size());
        t.rig().modelBind().forEach((id,bind)->assertEquals(bind,r.rig().orElseThrow().modelBind().get(id)));
        System.out.println("F4_ACTUAL baked ModelPart fixture virtual="+v.position()+" faces="+v.faceIndices().size()+" (synthetic anchors)");
    }
}
