package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedEntityModel;
import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox;
import com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Abnormal-case tests for {@link LionfishSourceRigAdapter}:
 * non-finite bind transforms, cyclic parent links, shared child references,
 * null entries, and empty boxName fallback to reflected field names.
 */
class LionfishSourceRigAdapterTest {
    private static final SkeletonKey KEY = new SkeletonKey("test:lionfish_rig", "TestModel");

    private static AdvancedModelBox box(AdvancedEntityModel<?> model, String name, float x, float y, float z) {
        AdvancedModelBox b = new AdvancedModelBox(model, name);
        b.setRotationPoint(x, y, z);
        b.setScale(1.0F, 1.0F, 1.0F);
        b.updateDefaultPose();
        return b;
    }

    @Test
    void rejectsNonFiniteBindTransformFailClosed() {
        AdvancedEntityModel<?> model = new AdvancedEntityModel<>() {
            final AdvancedModelBox root = box(this, "root", Float.NaN, 0.0F, 0.0F);

            @Override public Iterable<AdvancedModelBox> getAllParts() { return List.of(root); }
            @Override public void setupAnim(net.minecraft.world.entity.Entity e, float a, float b, float c, float d, float f) {}
            @Override public BasicModelPart root() { return root; }
        };
        assertThrows(IllegalArgumentException.class, () -> LionfishSourceRigAdapter.capture(model, KEY));
    }

    @Test
    void rejectsInfiniteScaleFailClosed() {
        AdvancedEntityModel<?> model = new AdvancedEntityModel<>() {
            final AdvancedModelBox root = box(this, "root", 0.0F, 0.0F, 0.0F);
            {
                root.defaultscaleX = Float.POSITIVE_INFINITY;
            }

            @Override public Iterable<AdvancedModelBox> getAllParts() { return List.of(root); }
            @Override public void setupAnim(net.minecraft.world.entity.Entity e, float a, float b, float c, float d, float f) {}
            @Override public BasicModelPart root() { return root; }
        };
        assertThrows(IllegalArgumentException.class, () -> LionfishSourceRigAdapter.capture(model, KEY));
    }

    @Test
    void terminatesSafelyOnCyclicParentLinksAndSharedChildren() {
        AdvancedEntityModel<?> model = new AdvancedEntityModel<>() {
            final AdvancedModelBox a = box(this, "node_a", 0.0F, 10.0F, 0.0F);
            final AdvancedModelBox b = box(this, "node_b", 0.0F, 20.0F, 0.0F);
            final AdvancedModelBox shared = box(this, "shared_child", 5.0F, 15.0F, 0.0F);
            {
                a.addChild(b);
                b.addChild(a); // cycle!
                a.addChild(shared);
                b.addChild(shared); // shared reference!
            }

            @Override public Iterable<AdvancedModelBox> getAllParts() { return Arrays.asList(null, a, b, shared); }
            @Override public void setupAnim(net.minecraft.world.entity.Entity e, float a1, float b1, float c1, float d1, float f1) {}
            @Override public BasicModelPart root() { return a; }
        };

        LionfishSourceRigAdapter.Capture capture = LionfishSourceRigAdapter.capture(model, KEY);
        assertEquals(3, capture.snapshot().nodes().size());
        assertFalse(capture.sourceNodes().isEmpty());
    }

    @Test
    void fallsBackToReflectedFieldNameWhenBoxNameIsEmptyAndCapturesDetachedRoot() {
        AdvancedEntityModel<?> model = new AdvancedEntityModel<>() {
            final AdvancedModelBox head = box(this, "", 0.0F, 24.0F, 0.0F);
            final AdvancedModelBox detachedRoot = box(this, "extra_root", 8.0F, 12.0F, 0.0F);

            @Override public Iterable<AdvancedModelBox> getAllParts() { return List.of(head, detachedRoot); }
            @Override public void setupAnim(net.minecraft.world.entity.Entity e, float a1, float b1, float c1, float d1, float f1) {}
            @Override public BasicModelPart root() { return head; }
        };

        LionfishSourceRigAdapter.Capture capture = LionfishSourceRigAdapter.capture(model, KEY);
        assertTrue(capture.snapshot().nodes().values().stream().anyMatch(n -> "head".equals(n.name())));
        assertTrue(capture.snapshot().nodes().values().stream().anyMatch(n -> "extra_root".equals(n.name())));
    }
}
