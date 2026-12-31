package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidSkinWeightResolver;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceNodeHeuristics;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import yesman.epicfight.api.client.model.Mesh;
import yesman.epicfight.api.client.model.MeshPartDefinition;
import yesman.epicfight.api.client.model.SingleGroupVertexBuilder;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec2f;
import yesman.epicfight.api.utils.math.Vec3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * One-time GeckoLib bind model -> Epic Fight skinned mesh conversion using the
 * same framework-neutral semantic analysis and skin weighting as other backends.
 */
public final class GeckoHumanoidMeshAdapter {
    private static final MeshPartDefinition PART = new RuntimeGeoPart("gecko_humanoid");

    public static Result analyseAndBake(
            BakedGeoModel model, SkeletonKey key, GeckoBindPoseOperations operations) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(operations, "operations");

        try {
            GeckoResolvedHumanoidRig resolved = GeckoResolvedHumanoidRig.resolve(model, key, operations);
            HumanoidSkeletonDescriptor descriptor = resolved.descriptor();
            HumanoidSkinWeightResolver weights = resolved.weights();

            operations.resetToInitial(model);

            List<SingleGroupVertexBuilder> vertices = new ArrayList<>();
            Map<MeshPartDefinition, IntList> indices = new LinkedHashMap<>();
            PoseStack stack = new PoseStack();

            int rootIndex = 0;
            for (GeoBone root : model.topLevelBones()) {
                bakeBone(
                        root,
                        "r" + rootIndex,
                        List.of(root.getName()),
                        stack,
                        weights,
                        vertices,
                        indices,
                        false,
                        operations
                );
                rootIndex++;
            }

            SkinnedMesh mesh = vertices.isEmpty()
                    ? null
                    : SingleGroupVertexBuilder.loadVertexInformation(vertices, indices);
            return mesh == null
                    ? Result.unsupported("mesh bake produced no body vertices")
                    : Result.supported(descriptor, mesh);
        } catch (Throwable throwable) {
            return Result.unsupported(
                    "shared Gecko humanoid pipeline failed: "
                            + throwable.getClass().getSimpleName()
                            + (throwable.getMessage() == null ? "" : " (" + throwable.getMessage() + ")")
            );
        }
    }

    private static void bakeBone(
            GeoBone bone,
            String nodeId,
            List<String> path,
            PoseStack stack,
            HumanoidSkinWeightResolver weights,
            List<SingleGroupVertexBuilder> vertices,
            Map<MeshPartDefinition, IntList> indices,
            boolean inheritedAttachment,
            GeckoBindPoseOperations operations) {
        if (bone == null) {
            return;
        }

        boolean attachment = inheritedAttachment || SourceNodeHeuristics.pathHasAttachment(path);

        operations.pushBone(stack, bone);

        if (!bone.isHidden() && !attachment && bone.getCubes() != null) {
            for (GeoCube cube : bone.getCubes()) {
                // Gecko armor fitting/reference cubes are deliberately present in
                // some entity GeoModels but are not body presentation geometry.
                // Baking them here makes their empty UVs cover the real entity and
                // can also occlude the actual ItemArmorGeoLayer result.
                if (GeckoGeometryHeuristics.isLayoutReferenceCube(bone, cube)) {
                    continue;
                }
                bakeCube(nodeId, cube, stack, weights, vertices, indices, operations);
            }
        }

        if (!bone.isHidingChildren() && bone.getChildBones() != null) {
            int childIndex = 0;
            for (GeoBone child : bone.getChildBones()) {
                List<String> childPath = new ArrayList<>(path);
                childPath.add(child.getName());
                bakeBone(
                        child,
                        nodeId + "/" + childIndex,
                        List.copyOf(childPath),
                        stack,
                        weights,
                        vertices,
                        indices,
                        attachment,
                        operations
                );
                childIndex++;
            }
        }

        stack.popPose();
    }

    private static void bakeCube(
            String nodeId,
            GeoCube cube,
            PoseStack stack,
            HumanoidSkinWeightResolver weights,
            List<SingleGroupVertexBuilder> vertices,
            Map<MeshPartDefinition, IntList> indices,
            GeckoBindPoseOperations operations) {
        if (cube == null || cube.quads() == null) {
            return;
        }

        operations.pushCube(stack, cube);

        for (GeoQuad quad : cube.quads()) {
            if (!isRenderableQuad(quad)) {
                continue;
            }

            Vector3f normal = operations.transformNormal(stack, quad.normal());
            GeoVertex[] qv = quad.vertices();
            Vector3f[] rawPos = new Vector3f[4];
            HumanoidSkinWeightResolver.SkinWeights[] cornerWeights =
                    new HumanoidSkinWeightResolver.SkinWeights[4];
            for (int i = 0; i < 4; i++) {
                rawPos[i] = new Vector3f(qv[i].position());
                SkeletonVec3 pos = operations.transformPosition(stack, new Vector3f(rawPos[i]));
                cornerWeights[i] = weights.weights(nodeId, pos);
            }

            // Production BIND: adaptive quad subdivision (consistent with ModelPart & Lionfish).
            boolean uVaries = SkinningSubdivision.weightsDiffer(cornerWeights[0], cornerWeights[1])
                    || SkinningSubdivision.weightsDiffer(cornerWeights[3], cornerWeights[2]);
            boolean vVaries = SkinningSubdivision.weightsDiffer(cornerWeights[0], cornerWeights[3])
                    || SkinningSubdivision.weightsDiffer(cornerWeights[1], cornerWeights[2]);
            // GeoVertex positions are in blocks (16 px = 1 block).
            float uLenPx = Math.max(rawPos[0].distance(rawPos[1]), rawPos[3].distance(rawPos[2])) * 16.0F;
            float vLenPx = Math.max(rawPos[0].distance(rawPos[3]), rawPos[1].distance(rawPos[2])) * 16.0F;
            int uSegs = SkinningSubdivision.segmentCount(uLenPx, uVaries);
            int vSegs = SkinningSubdivision.segmentCount(vLenPx, vVaries);

            int first = vertices.size();
            for (int vi = 0; vi <= vSegs; vi++) {
                float tv = (float) vi / (float) vSegs;
                for (int ui = 0; ui <= uSegs; ui++) {
                    float tu = (float) ui / (float) uSegs;
                    Vector3f top = new Vector3f(rawPos[0]).lerp(rawPos[1], tu);
                    Vector3f bot = new Vector3f(rawPos[3]).lerp(rawPos[2], tu);
                    Vector3f interpPos = top.lerp(bot, tv);
                    float interpU = lerp(lerp(qv[0].texU(), qv[1].texU(), tu), lerp(qv[3].texU(), qv[2].texU(), tu), tv);
                    float interpV = lerp(lerp(qv[0].texV(), qv[1].texV(), tu), lerp(qv[3].texV(), qv[2].texV(), tu), tv);
                    SkeletonVec3 position = operations.transformPosition(stack, interpPos);
                    HumanoidSkinWeightResolver.SkinWeights skin = weights.weights(nodeId, position);

                    vertices.add(new SingleGroupVertexBuilder()
                            .setPosition(new Vec3f(position.x(), position.y(), position.z()))
                            .setNormal(new Vec3f(normal.x(), normal.y(), normal.z()))
                            .setTextureCoordinate(new Vec2f(interpU, interpV))
                            .setEffectiveJointIDs(new Vec3f(skin.firstJoint(), skin.secondJoint(), 0.0F))
                            .setEffectiveJointWeights(new Vec3f(skin.firstWeight(), skin.secondWeight(), 0.0F))
                            .setEffectiveJointNumber(skin.count()));
                }
            }
            triangulateGrid(indices, first, uSegs, vSegs);
        }

        stack.popPose();
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static boolean isRenderableQuad(GeoQuad quad) {
        if (quad == null || quad.normal() == null) {
            return false;
        }
        GeoVertex[] vertices = quad.vertices();
        if (vertices == null || vertices.length != 4) {
            return false;
        }
        for (GeoVertex vertex : vertices) {
            if (vertex == null || vertex.position() == null) {
                return false;
            }
        }
        return true;
    }

    private static void triangulateGrid(
            Map<MeshPartDefinition, IntList> indices, int first, int uSegs, int vSegs) {
        IntList list = indices.computeIfAbsent(PART, ignored -> new IntArrayList());
        int row = uSegs + 1;
        for (int vi = 0; vi < vSegs; vi++) {
            for (int ui = 0; ui < uSegs; ui++) {
                int tl = first + vi * row + ui;
                int tr = tl + 1;
                int bl = tl + row;
                int br = bl + 1;
                // Exact same winding as legacy (0, 1, 3) and (3, 1, 2).
                add3(list, tl);
                add3(list, tr);
                add3(list, bl);
                add3(list, bl);
                add3(list, tr);
                add3(list, br);
            }
        }
    }

    private static void add3(IntList list, int value) {
        list.add(value);
        list.add(value);
        list.add(value);
    }

    public record Result(
            boolean supported,
            HumanoidSkeletonDescriptor descriptor,
            SkinnedMesh mesh,
            String reason) {
        static Result supported(HumanoidSkeletonDescriptor descriptor, SkinnedMesh mesh) {
            return new Result(true, descriptor, mesh, "ok");
        }

        static Result unsupported(String reason) {
            return new Result(false, null, null, reason);
        }
    }

    private record RuntimeGeoPart(String partName) implements MeshPartDefinition {
        @Override
        public Mesh.RenderProperties renderProperties() {
            return null;
        }

        @Override
        public Supplier<OpenMatrix4f> getModelPartAnimationProvider() {
            return () -> null;
        }
    }

    private GeckoHumanoidMeshAdapter() {
    }
}
