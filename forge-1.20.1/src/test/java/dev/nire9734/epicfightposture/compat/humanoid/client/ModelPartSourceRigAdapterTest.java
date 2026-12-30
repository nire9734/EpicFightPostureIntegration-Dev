package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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

    @Test
    void extractsDuckTypedRootAndMultiRootEntityModelsAndEnforcesGraphSafety() {
        ModelPart bipedRoot = buildSyntheticHumanoidRoot();
        EntityModel<Entity> duckRootModel = new EntityModel<Entity>() {
            @SuppressWarnings("unused")
            public ModelPart root() {
                return bipedRoot;
            }

            @Override
            public void setupAnim(Entity e, float a, float b, float c, float d, float f) {
            }

            @Override
            public void renderToBuffer(PoseStack ps, VertexConsumer vc, int l, int o, float r, float g, float b, float a) {
            }
        };
        var extracted = ModelPartSourceRigAdapter.extractPublicRoots(duckRootModel);
        assertTrue(extracted.isPresent());
        assertEquals(1, extracted.get().size());

        var baked = ModelPartHumanoidMeshAdapter.analyseAndBakeEntityModel(
                duckRootModel, new SkeletonKey("test:duck_humanoid", "duck"));
        assertTrue(baked.supported(), baked.reason());

        // Multi-root public parts() map
        ModelPart head = cubePart("head", -4, -8, -4, 8, 8, 8);
        ModelPart body = cubePart("body", -4, 0, -2, 8, 12, 4);
        EntityModel<Entity> multiRootModel = new EntityModel<Entity>() {
            @SuppressWarnings("unused")
            public Map<String, ModelPart> parts() {
                Map<String, ModelPart> m = new LinkedHashMap<>();
                m.put("head", head);
                m.put("body", body);
                return m;
            }

            @Override
            public void setupAnim(Entity e, float a, float b, float c, float d, float f) {
            }

            @Override
            public void renderToBuffer(PoseStack ps, VertexConsumer vc, int l, int o, float r, float g, float b, float a) {
            }
        };
        assertTrue(ModelPartSourceRigAdapter.extractPublicRoots(multiRootModel).isPresent());
        // Missing limbs -> safely rejected by humanoid profile pipeline.
        assertFalse(ModelPartHumanoidMeshAdapter.analyseAndBakeEntityModel(
                multiRootModel, new SkeletonKey("test:partial_multi", "partial")).supported());

        // Cross-root overlap (ancestor/descendant) must be rejected.
        ModelPart child = new ModelPart(List.of(), Map.of());
        ModelPart parent = new ModelPart(List.of(), Map.of("c", child));
        Map<String, ModelPart> overlapping = new LinkedHashMap<>();
        overlapping.put("parent", parent);
        overlapping.put("child", child);
        assertFalse(ModelPartSourceRigAdapter.validateRootGraph(overlapping));

        // Explicit cycle must be rejected safely without StackOverflowError.
        Map<String, ModelPart> aChildren = new LinkedHashMap<>();
        Map<String, ModelPart> bChildren = new LinkedHashMap<>();
        ModelPart a = new ModelPart(List.of(), aChildren);
        ModelPart b = new ModelPart(List.of(), bChildren);
        aChildren.put("b", b);
        bChildren.put("a", a);
        assertFalse(ModelPartSourceRigAdapter.validateRootGraph(Map.of("a", a)));

        // Dedicated vanilla HumanoidModel and SpiderModel stay excluded.
        HumanoidModel<LivingEntity> vanillaHumanoid = new HumanoidModel<>(
                LayerDefinition.create(HumanoidModel.createMesh(
                        net.minecraft.client.model.geom.builders.CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot());
        SpiderModel<Entity> vanillaSpider = new SpiderModel<>(
                SpiderModel.createSpiderBodyLayer().bakeRoot());
        assertTrue(ModelPartSourceRigAdapter.extractPublicRoots(vanillaHumanoid).isEmpty());
        assertTrue(ModelPartSourceRigAdapter.extractPublicRoots(vanillaSpider).isEmpty());

        // M-23: non-HierarchicalModel passes structural capture but is held by render-basis guard.
        assertFalse(ModelPartSourceRigAdapter.hasVerifiedStandardRenderBasis(duckRootModel));
        assertFalse(ModelPartSourceRigAdapter.hasVerifiedStandardRenderBasis(multiRootModel));

        // M-23: standard HierarchicalModel passes; custom renderToBuffer override is held.
        net.minecraft.client.model.HierarchicalModel<Entity> standardHierarchical =
                new net.minecraft.client.model.HierarchicalModel<Entity>() {
                    @Override public ModelPart root() { return bipedRoot; }
                    @Override public void setupAnim(Entity e, float a, float b, float c, float d, float f) {}
                };
        net.minecraft.client.model.HierarchicalModel<Entity> customRenderHierarchical =
                new net.minecraft.client.model.HierarchicalModel<Entity>() {
                    @Override public ModelPart root() { return bipedRoot; }
                    @Override public void setupAnim(Entity e, float a, float b, float c, float d, float f) {}
                    @Override public void renderToBuffer(PoseStack ps, VertexConsumer vc, int l, int o,
                                                         float r, float g, float b, float a) {}
                };
        assertTrue(ModelPartSourceRigAdapter.hasVerifiedStandardRenderBasis(standardHierarchical));
        assertFalse(ModelPartSourceRigAdapter.hasVerifiedStandardRenderBasis(customRenderHierarchical));
    }

    @Test
    void rejectsIntraRootSharedNodeOversizedCollectionAndNonPositiveScale() {
        // M-21: two parents within the SAME root referencing one shared child ModelPart.
        ModelPart shared = new ModelPart(List.of(), Map.of());
        ModelPart left = new ModelPart(List.of(), Map.of("shared", shared));
        ModelPart right = new ModelPart(List.of(), Map.of("shared", shared));
        ModelPart singleRoot = new ModelPart(List.of(), Map.of("left", left, "right", right));
        assertFalse(ModelPartSourceRigAdapter.validateRootGraph(Map.of("root", singleRoot)));

        // M-22: oversized Iterable (> 512) rejected during collection before graph validation.
        List<ModelPart> huge = new java.util.ArrayList<>(520);
        for (int i = 0; i < 520; i++) {
            huge.add(new ModelPart(List.of(), Map.of()));
        }
        EntityModel<Entity> hugeIterableModel = new EntityModel<Entity>() {
            @SuppressWarnings("unused")
            public Iterable<ModelPart> parts() { return huge; }
            @Override public void setupAnim(Entity e, float a, float b, float c, float d, float f) {}
            @Override public void renderToBuffer(PoseStack ps, VertexConsumer vc, int l, int o,
                                                 float r, float g, float b, float a) {}
        };
        assertTrue(ModelPartSourceRigAdapter.extractPublicRoots(hugeIterableModel).isEmpty());

        // M-22: oversized Map (> 512) rejected before entry enumeration.
        Map<String, ModelPart> hugeMap = new LinkedHashMap<>();
        for (int i = 0; i < 520; i++) {
            hugeMap.put("p" + i, new ModelPart(List.of(), Map.of()));
        }
        EntityModel<Entity> hugeMapModel = new EntityModel<Entity>() {
            @SuppressWarnings("unused")
            public Map<String, ModelPart> parts() { return hugeMap; }
            @Override public void setupAnim(Entity e, float a, float b, float c, float d, float f) {}
            @Override public void renderToBuffer(PoseStack ps, VertexConsumer vc, int l, int o,
                                                 float r, float g, float b, float a) {}
        };
        assertTrue(ModelPartSourceRigAdapter.extractPublicRoots(hugeMapModel).isEmpty());

        // M-23: negative / zero / NaN scale rejected.
        ModelPart badScale = new ModelPart(List.of(), Map.of());
        badScale.yScale = -1.0F;
        assertFalse(ModelPartSourceRigAdapter.validateRootGraph(Map.of("bad", badScale)));
        badScale.yScale = Float.NaN;
        assertFalse(ModelPartSourceRigAdapter.validateRootGraph(Map.of("bad", badScale)));
    }

    private static ModelPart buildSyntheticHumanoidRoot() {
        MeshDefinition mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create().addBox(-4, 0, -2, 8, 12, 4), PartPose.ZERO);
        root.addOrReplaceChild("head", CubeListBuilder.create().addBox(-4, -8, -4, 8, 8, 8), PartPose.ZERO);
        root.addOrReplaceChild("right_arm", CubeListBuilder.create().addBox(-3, -2, -2, 4, 12, 4), PartPose.offset(-5, 2, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create().addBox(-1, -2, -2, 4, 12, 4), PartPose.offset(5, 2, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create().addBox(-2, 0, -2, 4, 12, 4), PartPose.offset(-2, 12, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().addBox(-2, 0, -2, 4, 12, 4), PartPose.offset(2, 12, 0));
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }
}
