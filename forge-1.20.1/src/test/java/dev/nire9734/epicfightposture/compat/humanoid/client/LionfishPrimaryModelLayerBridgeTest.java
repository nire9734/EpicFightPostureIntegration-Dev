package dev.nire9734.epicfightposture.compat.humanoid.client;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LionfishPrimaryModelLayerBridgeTest {
    @Test
    void unchangedPrimaryVisibilityCanReusePreparedMesh() {
        DummyPart root = new DummyPart();
        DummyPart arm = new DummyPart();
        root.childModels.add(arm);
        DummyModel model = new DummyModel(root);

        LionfishPrimaryModelLayerBridge.VisibilitySnapshot snapshot =
                LionfishPrimaryModelLayerBridge.captureVisibility(model);

        assertNotNull(snapshot);
        assertTrue(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));
    }

    @Test
    void layerVisibilityChangeFallsBackToSourcePartReplay() {
        DummyPart root = new DummyPart();
        DummyPart armDecoration = new DummyPart();
        root.childModels.add(armDecoration);
        DummyModel model = new DummyModel(root);

        LionfishPrimaryModelLayerBridge.VisibilitySnapshot snapshot =
                LionfishPrimaryModelLayerBridge.captureVisibility(model);
        assertNotNull(snapshot);

        armDecoration.showModel = false;
        assertFalse(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));
    }

    @Test
    void hiddenStateChangeAlsoFallsBackToSourcePartReplay() {
        DummyPart root = new DummyPart();
        DummyModel model = new DummyModel(root);

        LionfishPrimaryModelLayerBridge.VisibilitySnapshot snapshot =
                LionfishPrimaryModelLayerBridge.captureVisibility(model);
        assertNotNull(snapshot);

        root.hidden = true;
        assertFalse(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));
    }

    @Test
    void hierarchicalModelReusesPrimaryMeshOnlyWhileVisibleAndDrawnMatch() {
        ModelPart child = new ModelPart(List.of(), Map.of());
        ModelPart root = new ModelPart(List.of(), Map.of("leg", child));
        HierarchicalModel<Entity> model = new HierarchicalModel<>() {
            @Override
            public ModelPart root() {
                return root;
            }

            @Override
            public void setupAnim(Entity entity, float a, float b, float c, float d, float e) {
            }
        };

        LionfishPrimaryModelLayerBridge.VisibilitySnapshot snapshot =
                LionfishPrimaryModelLayerBridge.captureVisibility(model);
        assertNotNull(snapshot);
        assertTrue(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));

        child.visible = false;
        assertFalse(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));
        child.visible = true;
        assertTrue(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));

        child.skipDraw = true;
        assertFalse(LionfishPrimaryModelLayerBridge.visibilityMatches(snapshot));
    }

    private static final class DummyModel {
        private final List<DummyPart> roots;

        private DummyModel(DummyPart root) {
            this.roots = List.of(root);
        }

        @SuppressWarnings("unused")
        public Iterable<DummyPart> parts() {
            return roots;
        }
    }

    private static final class DummyPart {
        @SuppressWarnings("unused")
        public boolean showModel = true;
        @SuppressWarnings("unused")
        public final List<DummyPart> childModels = new ArrayList<>();
        private boolean hidden;

        @SuppressWarnings("unused")
        public boolean isHidden() {
            return hidden;
        }
    }
}
