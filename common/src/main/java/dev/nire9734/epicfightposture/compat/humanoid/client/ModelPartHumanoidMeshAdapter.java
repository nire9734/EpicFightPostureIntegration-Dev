package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidSkinWeightResolver;
import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSemanticAnalysis;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.profile.BodyProfilePipeline;
import dev.nire9734.epicfightposture.compat.profile.HumanoidBodyProfileDetector;
import dev.nire9734.epicfightposture.compat.profile.ModelBackendKind;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;
import org.joml.Vector4f;
import yesman.epicfight.api.client.model.Mesh;
import yesman.epicfight.api.client.model.MeshPartDefinition;
import yesman.epicfight.api.client.model.SingleGroupVertexBuilder;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec2f;
import yesman.epicfight.api.utils.math.Vec3f;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/** One-time Minecraft HierarchicalModel/ModelPart -> Epic Fight SkinnedMesh baker. */
public final class ModelPartHumanoidMeshAdapter {
    private static final MeshPartDefinition PART = new RuntimeModelPart("modelpart_humanoid");
    private static volatile Field cubePolygonsField;
    private static final Map<Class<?>, PolygonFields> POLYGON_FIELDS = new HashMap<>();
    private static final Map<Class<?>, VertexFields> VERTEX_FIELDS = new HashMap<>();

    public static Result analyseAndBake(HierarchicalModel<?> model, SkeletonKey key) {
        return analyseAndBakeEntityModel(model, key);
    }

    /** Analyses and bakes any EntityModel whose public ModelPart roots pass safe graph validation. */
    public static Result analyseAndBakeEntityModel(EntityModel<?> model, SkeletonKey key) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(key, "key");
        try {
            ModelPartSourceRigAdapter.Capture capture = ModelPartSourceRigAdapter.captureEntityModel(model, key);
            BodyProfilePipeline.Outcome outcome = BodyProfilePipeline.defaultPipeline()
                    .evaluate(ModelBackendKind.MODEL_PART, capture.snapshot());
            if (!outcome.accepted()
                    || !(outcome.artifact() instanceof HumanoidBodyProfileDetector.HumanoidRigArtifact rig)) {
                return Result.unsupported(outcome.reason());
            }
            HumanoidSemanticAnalysis analysis = rig.analysis();
            HumanoidSkeletonDescriptor descriptor = rig.descriptor();
            HumanoidSkinWeightResolver weights = new HumanoidSkinWeightResolver(capture.snapshot(), analysis, descriptor);
            Set<String> excludedGeometry = ModelPartAlternateGeometry.excludedGeometryNodes(capture.snapshot(), analysis);
            SkinnedMesh mesh = bakeBody(capture, weights, excludedGeometry);
            ModelPartAttachmentPlan attachments = bakeAttachments(capture, weights, excludedGeometry);
            return mesh == null
                    ? Result.unsupported("mesh bake produced no body vertices")
                    : Result.supported(descriptor, mesh, attachments);
        } catch (Throwable throwable) {
            return Result.unsupported("ModelPart humanoid mesh bake failed: " + throwable.getClass().getSimpleName()
                    + (throwable.getMessage() == null ? "" : " (" + throwable.getMessage() + ")"));
        }
    }

    private static SkinnedMesh bakeBody(
            ModelPartSourceRigAdapter.Capture capture,
            HumanoidSkinWeightResolver weights,
            Set<String> excludedGeometry) throws ReflectiveOperationException {
        List<SingleGroupVertexBuilder> vertices = new ArrayList<>();
        Map<MeshPartDefinition, IntList> indices = new LinkedHashMap<>();

        // Attachment geometry is intentionally absent from the always-visible
        // body mesh. Mutually-exclusive alternate limb geometry is also omitted:
        // the independent semantic limbs are the deformation source while Epic
        // Fight owns the special-state pose.
        for (ModelPartSourceRigAdapter.CubeEntry entry : capture.cubes()) {
            if (!entry.attachment() && !excludedGeometry.contains(entry.nodeId())) {
                bakeCube(entry, weights, vertices, indices);
            }
        }

        return vertices.isEmpty()
                ? null
                : SingleGroupVertexBuilder.loadVertexInformation(vertices, indices);
    }

    private static ModelPartAttachmentPlan bakeAttachments(
            ModelPartSourceRigAdapter.Capture capture,
            HumanoidSkinWeightResolver weights,
            Set<String> excludedGeometry) throws ReflectiveOperationException {
        Map<String, List<ModelPartSourceRigAdapter.CubeEntry>> byNode = new LinkedHashMap<>();
        for (ModelPartSourceRigAdapter.CubeEntry entry : capture.cubes()) {
            if (entry.attachment() && !excludedGeometry.contains(entry.nodeId())) {
                byNode.computeIfAbsent(entry.nodeId(), ignored -> new ArrayList<>()).add(entry);
            }
        }

        List<ModelPartAttachmentPlan.Entry> attachments = new ArrayList<>();
        for (List<ModelPartSourceRigAdapter.CubeEntry> nodeEntries : byNode.values()) {
            if (nodeEntries.isEmpty()) {
                continue;
            }
            List<SingleGroupVertexBuilder> vertices = new ArrayList<>();
            Map<MeshPartDefinition, IntList> indices = new LinkedHashMap<>();
            for (ModelPartSourceRigAdapter.CubeEntry entry : nodeEntries) {
                bakeCube(entry, weights, vertices, indices);
            }
            if (vertices.isEmpty()) {
                continue;
            }
            SkinnedMesh attachmentMesh = SingleGroupVertexBuilder.loadVertexInformation(vertices, indices);
            attachments.add(new ModelPartAttachmentPlan.Entry(
                    nodeEntries.get(0).path(),
                    attachmentMesh
            ));
        }
        return new ModelPartAttachmentPlan(attachments);
    }

    private static void bakeCube(
            ModelPartSourceRigAdapter.CubeEntry entry,
            HumanoidSkinWeightResolver weights,
            List<SingleGroupVertexBuilder> vertices,
            Map<MeshPartDefinition, IntList> indices) throws ReflectiveOperationException {
        Object polygons = cubePolygonsField().get(entry.cube());
        if (polygons == null || !polygons.getClass().isArray()) {
            return;
        }

        for (int q = 0; q < Array.getLength(polygons); q++) {
            Object polygon = Array.get(polygons, q);
            if (polygon == null) {
                continue;
            }

            PolygonFields polygonFields = polygonFields(polygon.getClass());
            Object sourceVertices = polygonFields.vertices().get(polygon);
            Object normalValue = polygonFields.normal().get(polygon);
            if (sourceVertices == null
                    || !sourceVertices.getClass().isArray()
                    || Array.getLength(sourceVertices) != 4
                    || !(normalValue instanceof Vector3f sourceNormal)) {
                continue;
            }

            Vector3f normal = new Vector3f(sourceNormal);
            normal.mul(entry.normal());
            if (normal.lengthSquared() > 1.0E-8F) {
                normal.normalize();
            }

            Vector3f[] rawPos = new Vector3f[4];
            float[] rawU = new float[4];
            float[] rawV = new float[4];
            HumanoidSkinWeightResolver.SkinWeights[] cornerWeights =
                    new HumanoidSkinWeightResolver.SkinWeights[4];
            boolean ok = true;
            for (int v = 0; v < 4; v++) {
                Object sourceVertex = Array.get(sourceVertices, v);
                if (sourceVertex == null) {
                    ok = false;
                    break;
                }
                VertexFields vertexFields = vertexFields(sourceVertex.getClass());
                Object positionValue = vertexFields.position().get(sourceVertex);
                if (!(positionValue instanceof Vector3f sourcePosition)) {
                    ok = false;
                    break;
                }
                rawPos[v] = sourcePosition;
                rawU[v] = vertexFields.u().getFloat(sourceVertex);
                rawV[v] = vertexFields.v().getFloat(sourceVertex);
                SkeletonVec3 position = transformModelPos(sourcePosition, entry.pose());
                cornerWeights[v] = weights.weights(entry.nodeId(), position);
            }
            if (!ok) {
                continue;
            }

            // Production BIND: adaptive quad subdivision (matches LionfishHumanoidMeshAdapter)
            // for oversized ModelPart limbs/torsos whose corner skin weights vary.
            boolean uVaries = SkinningSubdivision.weightsDiffer(cornerWeights[0], cornerWeights[1])
                    || SkinningSubdivision.weightsDiffer(cornerWeights[3], cornerWeights[2]);
            boolean vVaries = SkinningSubdivision.weightsDiffer(cornerWeights[0], cornerWeights[3])
                    || SkinningSubdivision.weightsDiffer(cornerWeights[1], cornerWeights[2]);
            float uLenPx = Math.max(rawPos[0].distance(rawPos[1]), rawPos[3].distance(rawPos[2]));
            float vLenPx = Math.max(rawPos[0].distance(rawPos[3]), rawPos[1].distance(rawPos[2]));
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
                    float interpU = lerp(lerp(rawU[0], rawU[1], tu), lerp(rawU[3], rawU[2], tu), tv);
                    float interpV = lerp(lerp(rawV[0], rawV[1], tu), lerp(rawV[3], rawV[2], tu), tv);
                    SkeletonVec3 position = transformModelPos(interpPos, entry.pose());
                    HumanoidSkinWeightResolver.SkinWeights skin = weights.weights(entry.nodeId(), position);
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
    }

    private static SkeletonVec3 transformModelPos(Vector3f sourcePosition, org.joml.Matrix4f pose) {
        Vector4f p = new Vector4f(
                sourcePosition.x() / 16.0F,
                sourcePosition.y() / 16.0F,
                sourcePosition.z() / 16.0F,
                1.0F
        );
        p.mul(pose);
        return new SkeletonVec3(p.x(), p.y(), p.z());
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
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

    private static Field cubePolygonsField() throws ReflectiveOperationException {
        if (cubePolygonsField != null) {
            return cubePolygonsField;
        }
        synchronized (ModelPartHumanoidMeshAdapter.class) {
            if (cubePolygonsField == null) {
                for (Field field : ModelPart.Cube.class.getDeclaredFields()) {
                    if (field.getType().isArray()) {
                        field.setAccessible(true);
                        cubePolygonsField = field;
                        break;
                    }
                }
                if (cubePolygonsField == null) {
                    throw new NoSuchFieldException("ModelPart.Cube polygon array");
                }
            }
            return cubePolygonsField;
        }
    }

    private static synchronized PolygonFields polygonFields(Class<?> type) throws ReflectiveOperationException {
        PolygonFields cached = POLYGON_FIELDS.get(type);
        if (cached != null) {
            return cached;
        }

        Field vertices = null;
        Field normal = null;
        for (Field field : type.getDeclaredFields()) {
            if (field.getType().isArray()) {
                vertices = field;
            } else if (Vector3f.class.isAssignableFrom(field.getType())) {
                normal = field;
            }
        }
        if (vertices == null || normal == null) {
            throw new NoSuchFieldException("ModelPart polygon fields");
        }
        vertices.setAccessible(true);
        normal.setAccessible(true);
        PolygonFields result = new PolygonFields(vertices, normal);
        POLYGON_FIELDS.put(type, result);
        return result;
    }

    private static synchronized VertexFields vertexFields(Class<?> type) throws ReflectiveOperationException {
        VertexFields cached = VERTEX_FIELDS.get(type);
        if (cached != null) {
            return cached;
        }

        Field position = null;
        Field namedU = null;
        Field namedV = null;
        List<Field> floats = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (Vector3f.class.isAssignableFrom(field.getType())) {
                position = field;
            } else if (field.getType() == float.class) {
                floats.add(field);
                if ("u".equals(field.getName())) {
                    namedU = field;
                } else if ("v".equals(field.getName())) {
                    namedV = field;
                }
            }
        }
        if (position == null || floats.size() < 2) {
            throw new NoSuchFieldException("ModelPart vertex fields");
        }

        Field u = namedU != null ? namedU : floats.get(0);
        Field v = namedV != null ? namedV : floats.get(1);
        position.setAccessible(true);
        u.setAccessible(true);
        v.setAccessible(true);
        VertexFields result = new VertexFields(position, u, v);
        VERTEX_FIELDS.put(type, result);
        return result;
    }

    public record Result(
            boolean supported,
            HumanoidSkeletonDescriptor descriptor,
            SkinnedMesh mesh,
            ModelPartAttachmentPlan attachments,
            String reason) {
        static Result supported(
                HumanoidSkeletonDescriptor descriptor,
                SkinnedMesh mesh,
                ModelPartAttachmentPlan attachments) {
            return new Result(true, descriptor, mesh, attachments, "ok");
        }

        static Result unsupported(String reason) {
            return new Result(false, null, null, new ModelPartAttachmentPlan(List.of()), reason);
        }
    }

    private record PolygonFields(Field vertices, Field normal) {
    }

    private record VertexFields(Field position, Field u, Field v) {
    }

    private record RuntimeModelPart(String partName) implements MeshPartDefinition {
        @Override
        public Mesh.RenderProperties renderProperties() {
            return null;
        }

        @Override
        public Supplier<OpenMatrix4f> getModelPartAnimationProvider() {
            return () -> null;
        }
    }

    private ModelPartHumanoidMeshAdapter() {
    }
}
