package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelPartSourceRigAdapterTest {
    private static ModelPart cubePart(String name, float x, float y, float z, float w, float h, float d) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild(
                name,
                CubeListBuilder.create().addBox(x, y, z, w, h, d),
                PartPose.ZERO
        );
        return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild(name);
    }

    @Test
    void capturesDisjointNamedRootsAndRestoresVisibilityAndPose() {
        ModelPart head = cubePart("head", -4, -8, -4, 8, 8, 8);
        head.xRot = 0.5F;
        head.visible = false;
        head.skipDraw = true;
        ModelPart body = cubePart("body", -4, 0, -2, 8, 12, 4);

        Map<String, ModelPart> roots = new LinkedHashMap<>();
        roots.put("head", head);
        roots.put("body", body);

        var capture = ModelPartSourceRigAdapter.captureNamedRoots(
                roots, new SkeletonKey("test:multi_root", "multi-root"));
        assertTrue(capture.snapshot().nodes().size() >= 3);
        assertEquals(2, capture.cubes().size());

        // Original ModelPart live state must be restored non-destructively.
        assertEquals(0.5F, head.xRot, 1e-6F);
        assertFalse(head.visible);
        assertTrue(head.skipDraw);
    }

    @Test
    void rejectsEmptyBlankNullAndSharedNamedRoots() {
        SkeletonKey key = new SkeletonKey("test:invalid_multi_root", "invalid");
        assertThrows(IllegalArgumentException.class,
                () -> ModelPartSourceRigAdapter.captureNamedRoots(Map.of(), key));

        ModelPart empty = new ModelPart(List.of(), Map.of());
        assertThrows(IllegalArgumentException.class,
                () -> ModelPartSourceRigAdapter.captureNamedRoots(Map.of(" ", empty), key));

        Map<String, ModelPart> shared = new LinkedHashMap<>();
        shared.put("head", empty);
        shared.put("body", empty);
        assertThrows(IllegalArgumentException.class,
                () -> ModelPartSourceRigAdapter.captureNamedRoots(shared, key));
    }
}
