package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.*;

class MeshSkinnerInputTest {
    @Test void actualSpiderRigidTopologyAndIndependentLegMotion(){
        var t=RigMatchInputTest.spider();var a=MeshSkinnerTest.identity(t);
        var r=MeshSkinnerTest.build(t,a);var m=r.mesh().orElseThrow();var raw=t.mesh().value().orElseThrow();
        assertEquals(raw.vertices(),m.vertices());assertEquals(raw.faces(),m.faces());
        String leg=m.rig().joints().stream().filter(j->j.name().contains("leg")).findFirst().orElseThrow().id();
        var p=PoseRetargeterTest.rotate(m.rig(),leg,new Vec3(0,1,0),.5);
        var d=CpuSkinner.deform(m,p);int moved=0,fixed=0;
        for(int i=0;i<m.vertices().size();i++){
            var v=m.vertices().get(i);double delta=v.position().subtract(d.vertices().get(i).position()).length();
            if(v.skin().influences().get(0).jointId().equals(leg)){if(delta>1e-6)moved++;}
            else {assertEquals(0,delta,1e-8);fixed++;}
        }
        assertTrue(moved>0&&fixed>0);assertEquals(0,r.metrics().orElseThrow().splitFaces());
        System.out.println("F7_ACTUAL Spider "+r.metrics().orElseThrow()+" moved="+moved+" fixed="+fixed+" displacement="+d.maxDisplacement());
    }
    @Test void bakedMinecraftCubeSplitPreservesUvsAndNormals(){
        var def=new MeshDefinition();
        var limb=def.getRoot().addOrReplaceChild("limb",CubeListBuilder.create().texOffs(0,0).addBox(0,-2,-2,16,4,4),PartPose.ZERO);
        limb.addOrReplaceChild("end",CubeListBuilder.create(),PartPose.offset(16,0,0));
        var t=ModelPartSnapshotAdapter.capture(LayerDefinition.create(def,64,64).bakeRoot(),"test:segment",Evidence.Observation.absent(RigMatchInputTest.E),0);
        var s=RigAugmenterTest.source(.5);String parent="r0/4:limb",child=parent+"/3:end";
        var match=RigAugmenterTest.anchors(s,t,Map.of("a",parent,"b",child),Set.of());
        var a=augment(t,List.of(new Request(Action.GUARD_BREAK,"fixture",s,match,List.of(new Required("mid","bend")))));
        var r=MeshSkinnerTest.build(t,a);var m=r.mesh().orElseThrow();
        assertEquals(4,r.metrics().orElseThrow().splitFaces());assertEquals(2,r.metrics().orElseThrow().maxInfluences());
        for(var v:m.vertices())assertTrue(v.uvSets().value().isPresent()&&v.normal().value().isPresent());
        assertEquals(0,r.metrics().orElseThrow().maxBindPositionError(),1e-8);
        var p=PoseRetargeterTest.rotate(m.rig(),a.virtuals().get(0).id(),new Vec3(0,0,1),.5);
        var d=CpuSkinner.deform(m,p);assertTrue(d.maxDisplacement()>.05);
        System.out.println("F7_ACTUAL baked ModelPart synthetic anchors "+r.metrics().orElseThrow()+" displacement="+d.maxDisplacement());
    }
}
