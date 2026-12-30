package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceNodeHeuristics;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceNodeSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigidTransform;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Converts Minecraft HierarchicalModel/ModelPart bind rigs into EFPI's common source rig. */
public final class ModelPartSourceRigAdapter {
    private static final float SCALE_EPSILON = 1.0E-5F;
    private static final float GEOMETRY_EPSILON = 1.0E-5F;
    private static final int MAX_MODEL_PART_DEPTH = 32;
    private static final int MAX_MODEL_PART_COUNT = 512;
    private static volatile Field modelPartChildrenField;
    private static volatile boolean modelPartChildrenLookupAttempted;

    public static Capture capture(HierarchicalModel<?> model, SkeletonKey key) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(key, "key");
        ModelPart root = Objects.requireNonNull(model.root(), "HierarchicalModel root");
        return captureRoot(root, key);
    }

    /**
     * Safely extracts public, non-overlapping, acyclic {@link ModelPart} roots
     * from either a {@link HierarchicalModel} or a non-{@code HierarchicalModel}
     * {@link EntityModel} that exposes an explicit public root API (zero-arg
     * {@code root(): ModelPart}, {@code parts()}/{@code getParts()}, or public
     * zero-arg {@code ModelPart} getters on the model subclass).
     *
     * <p>Vanilla {@link HumanoidModel} and {@link SpiderModel} are intentionally
     * excluded so dedicated vanilla backends remain unambiguous. Private fields
     * on arbitrary model classes are never guessed or reflected.</p>
     */
    public static Optional<Map<String, ModelPart>> extractPublicRoots(EntityModel<?> model) {
        if (model == null || model instanceof HumanoidModel<?> || model instanceof SpiderModel<?>) {
            return Optional.empty();
        }
        try {
            if (model instanceof HierarchicalModel<?> hierarchical) {
                ModelPart root = hierarchical.root();
                if (root == null || !validateRootGraph(Map.of("root", root))) {
                    return Optional.empty();
                }
                return Optional.of(Map.of("root", root));
            }

            LinkedHashMap<String, ModelPart> roots = collectPublicRoots(model);
            if (roots.isEmpty() || !validateRootGraph(roots)) {
                return Optional.empty();
            }
            return Optional.of(Collections.unmodifiableMap(roots));
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    /** Captures any supported {@link EntityModel} whose public roots pass graph validation. */
    public static Capture captureEntityModel(EntityModel<?> model, SkeletonKey key) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(key, "key");
        if (model instanceof HierarchicalModel<?> hierarchical) {
            return capture(hierarchical, key);
        }
        Map<String, ModelPart> roots = extractPublicRoots(model)
                .orElseThrow(() -> new IllegalArgumentException(
                        "EntityModel exposes no safe public ModelPart roots: " + model.getClass().getName()));
        if (roots.size() == 1) {
            return captureRoot(roots.values().iterator().next(), key);
        }
        return captureNamedRoots(roots, key);
    }

    private static LinkedHashMap<String, ModelPart> collectPublicRoots(EntityModel<?> model)
            throws ReflectiveOperationException {
        LinkedHashMap<String, ModelPart> roots = new LinkedHashMap<>();
        Class<?> type = model.getClass();

        // 1. Duck-typed public zero-arg root(): ModelPart
        Method rootMethod = findPublicZeroArg(type, "root");
        if (rootMethod != null && ModelPart.class.isAssignableFrom(rootMethod.getReturnType())) {
            Object value = rootMethod.invoke(model);
            if (value instanceof ModelPart part) {
                roots.put("root", part);
                return roots;
            }
            return new LinkedHashMap<>();
        }

        // 2. Public zero-arg parts() / getParts() returning Map<String, ModelPart> or Iterable<ModelPart>
        for (String name : new String[]{"parts", "getParts"}) {
            Method method = findPublicZeroArg(type, name);
            if (method == null) {
                continue;
            }
            Object value = method.invoke(model);
            if (value instanceof Map<?, ?> map && !map.isEmpty()) {
                // M-22: enforce bound before enumerating/collecting entries.
                if (map.size() > MAX_MODEL_PART_COUNT) {
                    return new LinkedHashMap<>();
                }
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (roots.size() >= MAX_MODEL_PART_COUNT) {
                        return new LinkedHashMap<>();
                    }
                    if (!(entry.getKey() instanceof String k) || k.isBlank()
                            || !(entry.getValue() instanceof ModelPart part)) {
                        return new LinkedHashMap<>();
                    }
                    if (roots.put(k, part) != null) {
                        return new LinkedHashMap<>();
                    }
                }
                return roots;
            }
            if (value instanceof Iterable<?> iterable) {
                int i = 0;
                for (Object item : iterable) {
                    // M-22: stop enumerating immediately once the node limit is exceeded.
                    if (i >= MAX_MODEL_PART_COUNT) {
                        return new LinkedHashMap<>();
                    }
                    if (!(item instanceof ModelPart part)) {
                        return new LinkedHashMap<>();
                    }
                    roots.put("part_" + (i++), part);
                }
                if (!roots.isEmpty()) {
                    return roots;
                }
            }
        }

        // 3. Explicit public zero-arg ModelPart getters declared on concrete model subclasses.
        Class<?> cursor = type;
        while (cursor != null
                && cursor != Object.class
                && cursor != EntityModel.class
                && cursor != AgeableListModel.class
                && cursor != HierarchicalModel.class) {
            for (Method method : cursor.getDeclaredMethods()) {
                if (roots.size() >= MAX_MODEL_PART_COUNT) {
                    return new LinkedHashMap<>();
                }
                int mods = method.getModifiers();
                if (!Modifier.isPublic(mods) || Modifier.isStatic(mods) || method.isSynthetic()
                        || method.getParameterCount() != 0
                        || !ModelPart.class.isAssignableFrom(method.getReturnType())) {
                    continue;
                }
                String name = method.getName();
                if (roots.containsKey(name)) {
                    continue;
                }
                Object value = method.invoke(model);
                if (value instanceof ModelPart part) {
                    roots.put(name, part);
                } else {
                    return new LinkedHashMap<>();
                }
            }
            cursor = cursor.getSuperclass();
        }
        return roots;
    }

    /**
     * M-23: Distinguishes structural public {@link ModelPart} extraction from
     * a verified, reproducible render-time coordinate basis.
     *
     * <p>Only {@link HierarchicalModel} subclasses that inherit the standard
     * {@code renderToBuffer -> root().render(...)} contract without overriding it
     * are admitted automatically. Non-{@code HierarchicalModel} {@code EntityModel}s
     * (whose {@code renderToBuffer} is abstract/custom) and models with custom
     * {@code renderToBuffer} overrides may apply arbitrary {@code PoseStack}
     * scales, translations, rotations, or conditionals, so they are held rather
     * than assumed to match {@link #canonicalModelStack()}.</p>
     */
    public static boolean hasVerifiedStandardRenderBasis(EntityModel<?> model) {
        if (model == null || model instanceof HumanoidModel<?> || model instanceof SpiderModel<?>) {
            return false;
        }
        if (!(model instanceof HierarchicalModel<?>)) {
            return false;
        }
        Class<?> type = model.getClass();
        while (type != null && type != Object.class) {
            for (Method method : type.getDeclaredMethods()) {
                int mods = method.getModifiers();
                if (Modifier.isStatic(mods) || method.isSynthetic()) {
                    continue;
                }
                String name = method.getName();
                if (!"renderToBuffer".equals(name) && !"m_7695_".equals(name)) {
                    continue;
                }
                if (method.getParameterCount() == 8 || method.getParameterCount() == 5) {
                    return type == HierarchicalModel.class;
                }
            }
            if (type == HierarchicalModel.class) {
                return true;
            }
            type = type.getSuperclass();
        }
        return false;
    }

    private static Method findPublicZeroArg(Class<?> type, String name) {
        try {
            Method method = type.getMethod(name);
            int mods = method.getModifiers();
            return Modifier.isPublic(mods) && !Modifier.isStatic(mods) && !method.isSynthetic()
                    ? method
                    : null;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    /**
     * Validates that roots are non-null, uniquely keyed, pairwise disjoint,
     * acyclic, and within strict depth/node limits before calling {@code getAllParts()}.
     */
    static boolean validateRootGraph(Map<String, ModelPart> roots) {
        if (roots == null || roots.isEmpty()) {
            return false;
        }
        Set<ModelPart> rootSet = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Map.Entry<String, ModelPart> entry : roots.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) {
                return false;
            }
            if (!rootSet.add(entry.getValue())) {
                // Duplicate/shared root instance.
                return false;
            }
        }

        Field childrenField = findModelPartChildrenField();
        if (childrenField == null) {
            return false;
        }

        Set<ModelPart> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        int[] totalVisited = {0};
        for (ModelPart root : roots.values()) {
            if (!dfsValidate(root, 0, visited, childrenField, totalVisited)) {
                return false;
            }
        }
        return true;
    }

    private static boolean dfsValidate(
            ModelPart node,
            int depth,
            Set<ModelPart> visited,
            Field childrenField,
            int[] totalVisited) {
        if (node == null || depth > MAX_MODEL_PART_DEPTH) {
            return false;
        }
        // M-21: reject cycles, cross-root overlaps, AND intra-root multi-parent shared nodes.
        if (!visited.add(node)) {
            return false;
        }
        if (++totalVisited[0] > MAX_MODEL_PART_COUNT) {
            return false;
        }
        // M-23: require finite initial pose and finite positive scale on every node.
        PartPose init = node.getInitialPose();
        if (!Float.isFinite(init.x) || !Float.isFinite(init.y) || !Float.isFinite(init.z)
                || !Float.isFinite(init.xRot) || !Float.isFinite(init.yRot) || !Float.isFinite(init.zRot)
                || !Float.isFinite(node.xScale) || !Float.isFinite(node.yScale) || !Float.isFinite(node.zScale)
                || node.xScale <= 0.0F || node.yScale <= 0.0F || node.zScale <= 0.0F) {
            return false;
        }
        try {
            Object rawChildren = childrenField.get(node);
            if (rawChildren instanceof Map<?, ?> map) {
                for (Object childObj : map.values()) {
                    if (!(childObj instanceof ModelPart child)) {
                        return false;
                    }
                    if (!dfsValidate(child, depth + 1, visited, childrenField, totalVisited)) {
                        return false;
                    }
                }
            }
        } catch (IllegalAccessException ignored) {
            return false;
        }
        return true;
    }

    private static Field findModelPartChildrenField() {
        if (modelPartChildrenLookupAttempted) {
            return modelPartChildrenField;
        }
        synchronized (ModelPartSourceRigAdapter.class) {
            if (!modelPartChildrenLookupAttempted) {
                for (Field field : ModelPart.class.getDeclaredFields()) {
                    if (Map.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers())) {
                        try {
                            field.setAccessible(true);
                            modelPartChildrenField = field;
                            break;
                        } catch (Throwable ignored) {
                            break;
                        }
                    }
                }
                modelPartChildrenLookupAttempted = true;
            }
            return modelPartChildrenField;
        }
    }

    /**
     * Converts multiple explicit, disjoint named {@link ModelPart} roots (e.g.
     * {@code AgeableListModel} head/body parts or custom multi-root {@code EntityModel}
     * rigs) without speculative reflection or guessed poses.
     *
     * <p>Rejects null/blank names, null parts, and shared root instances to
     * guarantee non-destructive capture and deterministic hierarchy ownership.</p>
     */
    public static Capture captureNamedRoots(Map<String, ModelPart> namedRoots, SkeletonKey key) {
        Objects.requireNonNull(namedRoots, "namedRoots");
        Objects.requireNonNull(key, "key");
        if (namedRoots.isEmpty()) {
            throw new IllegalArgumentException("Multi-root ModelPart rig exposes no roots");
        }
        LinkedHashMap<String, ModelPart> validated = new LinkedHashMap<>(namedRoots.size());
        IdentityHashMap<ModelPart, String> seen = new IdentityHashMap<>(namedRoots.size());
        for (Map.Entry<String, ModelPart> entry : namedRoots.entrySet()) {
            String name = entry.getKey();
            ModelPart part = entry.getValue();
            if (name == null || name.isBlank() || part == null) {
                throw new IllegalArgumentException("Multi-root ModelPart entry must have non-blank name and non-null part");
            }
            if (seen.put(part, name) != null) {
                throw new IllegalArgumentException("Multi-root ModelPart rig contains duplicate/shared root instance: " + name);
            }
            validated.put(name, part);
        }
        ModelPart syntheticRoot = new ModelPart(List.of(), validated);
        return captureRoot(syntheticRoot, key);
    }

    /**
     * Converts any explicit {@link ModelPart} root tree (including non-{@code HierarchicalModel}
     * rigs such as vanilla {@code EntityModel} or {@code AgeableListModel} wrappers) without
     * speculative reflection or guessed poses.
     */
    public static Capture captureRoot(ModelPart root, SkeletonKey key) {
        Objects.requireNonNull(root, "ModelPart root");
        Objects.requireNonNull(key, "key");
        List<ModelPart> allParts = root.getAllParts().toList();
        if (allParts.isEmpty()) {
            throw new IllegalArgumentException("HierarchicalModel exposes no ModelPart nodes");
        }

        IdentityHashMap<ModelPart, PartState> savedState = new IdentityHashMap<>();
        for (ModelPart part : allParts) {
            savedState.put(part, new PartState(part.storePose(), part.visible, part.skipDraw));
            part.resetPose();
            part.visible = true;
            part.skipDraw = false;
        }

        LinkedHashMap<String, List<String>> paths = new LinkedHashMap<>();
        paths.put("r0", List.of());
        List<CubeEntry> cubes = new ArrayList<>();
        try {
            PoseStack visitorStack = canonicalModelStack();
            root.visit(visitorStack, (pose, path, cubeIndex, cube) -> {
                List<String> segments = parsePath(path);
                registerPrefixes(paths, segments);
                cubes.add(new CubeEntry(
                        nodeId(segments),
                        List.copyOf(segments),
                        cube,
                        new Matrix4f(pose.pose()),
                        new Matrix3f(pose.normal()),
                        SourceNodeHeuristics.pathHasAttachment(segments)
                ));
            });
        } finally {
            for (Map.Entry<ModelPart, PartState> entry : savedState.entrySet()) {
                ModelPart part = entry.getKey();
                PartState state = entry.getValue();
                part.loadPose(state.pose());
                part.visible = state.visible();
                part.skipDraw = state.skipDraw();
            }
        }

        if (cubes.isEmpty()) {
            throw new IllegalArgumentException("HierarchicalModel produced no ModelPart cubes");
        }

        Map<String, List<CubeEntry>> cubesByNode = new LinkedHashMap<>();
        for (CubeEntry cube : cubes) {
            cubesByNode.computeIfAbsent(cube.nodeId(), ignored -> new ArrayList<>()).add(cube);
        }

        List<Map.Entry<String, List<String>>> orderedPaths = paths.entrySet().stream()
                .sorted(Comparator.comparingInt(entry -> entry.getValue().size()))
                .toList();

        LinkedHashMap<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        LinkedHashMap<String, ModelPart> sourceNodes = new LinkedHashMap<>();
        BoundsAccumulator globalGeometry = new BoundsAccumulator();
        BoundsAccumulator globalPivots = new BoundsAccumulator();
        boolean[] nonUniformScale = {false};

        for (Map.Entry<String, List<String>> entry : orderedPaths) {
            String id = entry.getKey();
            List<String> segments = entry.getValue();
            ModelPart part = resolvePart(root, segments);
            sourceNodes.put(id, part);

            PoseStack bindStack = canonicalModelStack();
            ModelPart cursor = root;
            applyBindTransform(bindStack, cursor, nonUniformScale);
            for (String segment : segments) {
                cursor = cursor.getChild(segment);
                applyBindTransform(bindStack, cursor, nonUniformScale);
            }

            Matrix4f bindPose = new Matrix4f(bindStack.last().pose());
            SkeletonVec3 pivot = transformPoint(bindPose, 0.0F, 0.0F, 0.0F);
            globalPivots.include(pivot);
            Quaternionf q = bindPose.getUnnormalizedRotation(new Quaternionf());
            RigidTransform transform = new RigidTransform(
                    pivot,
                    new SkeletonQuat(q.x(), q.y(), q.z(), q.w())
            );

            boolean attachment = SourceNodeHeuristics.pathHasAttachment(segments);
            BoundsAccumulator own = new BoundsAccumulator();
            for (CubeEntry cube : cubesByNode.getOrDefault(id, List.of())) {
                BodyBounds cubeBounds = captureCubeBounds(cube.pose(), cube.cube());
                if (cubeBounds != null) {
                    own.include(cubeBounds);
                    if (!attachment) {
                        globalGeometry.include(cubeBounds);
                    }
                }
            }

            Optional<BodyBounds> ownBounds = attachment ? Optional.empty() : own.toBounds();
            boolean renderable = ownBounds.map(bounds -> bounds.width() > GEOMETRY_EPSILON
                    || bounds.height() > GEOMETRY_EPSILON
                    || bounds.depth() > GEOMETRY_EPSILON).orElse(false);

            String rawName = segments.isEmpty() ? "root" : segments.get(segments.size() - 1);
            String parentId = segments.isEmpty()
                    ? null
                    : nodeId(segments.subList(0, segments.size() - 1));
            nodes.put(id, new SourceNodeSnapshot(
                    id,
                    semanticName(rawName),
                    Optional.ofNullable(parentId),
                    transform,
                    ownBounds,
                    renderable
            ));
        }

        BodyBounds bounds = globalGeometry.toBounds().or(() -> globalPivots.toBounds())
                .orElseThrow(() -> new IllegalArgumentException("ModelPart rig produced no finite bind-space bounds"));
        SourceRigSnapshot snapshot = new SourceRigSnapshot(key, nodes, bounds, nonUniformScale[0]);
        RigFixtureCapture.capture(snapshot);
        return new Capture(snapshot, Map.copyOf(sourceNodes), List.copyOf(cubes));
    }

    /** Matches Epic Fight's vanilla model conversion basis. */
    static PoseStack canonicalModelStack() {
        PoseStack stack = new PoseStack();
        stack.scale(-1.0F, -1.0F, 1.0F);
        stack.translate(0.0F, -1.5F, 0.0F);
        return stack;
    }

    private static void applyBindTransform(PoseStack stack, ModelPart part, boolean[] nonUniformScale) {
        PartPose pose = part.getInitialPose();
        stack.translate(pose.x / 16.0F, pose.y / 16.0F, pose.z / 16.0F);
        if (pose.xRot != 0.0F || pose.yRot != 0.0F || pose.zRot != 0.0F) {
            stack.mulPose(new Quaternionf().rotationZYX(pose.zRot, pose.yRot, pose.xRot));
        }
        if (Math.abs(part.xScale - part.yScale) > SCALE_EPSILON
                || Math.abs(part.xScale - part.zScale) > SCALE_EPSILON
                || Math.abs(part.yScale - part.zScale) > SCALE_EPSILON) {
            nonUniformScale[0] = true;
        }
        stack.scale(part.xScale, part.yScale, part.zScale);
    }

    private static ModelPart resolvePart(ModelPart root, List<String> segments) {
        ModelPart cursor = root;
        for (String segment : segments) {
            cursor = cursor.getChild(segment);
        }
        return cursor;
    }

    private static void registerPrefixes(Map<String, List<String>> paths, List<String> segments) {
        for (int i = 1; i <= segments.size(); i++) {
            List<String> prefix = List.copyOf(segments.subList(0, i));
            paths.putIfAbsent(nodeId(prefix), prefix);
        }
    }

    private static List<String> parsePath(String path) {
        if (path == null || path.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String segment : path.split("/")) {
            if (!segment.isBlank()) {
                result.add(segment);
            }
        }
        return List.copyOf(result);
    }

    private static String nodeId(List<String> segments) {
        return segments.isEmpty() ? "r0" : "r0/" + String.join("/", segments);
    }

    /**
     * Common exporter aliases that still mean the second deforming limb segment.
     * Canonicalizing here keeps the framework-neutral semantic analyzer strict.
     */
    private static String semanticName(String rawName) {
        String normalized = rawName == null
                ? ""
                : rawName.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return switch (normalized) {
            case "rightfrontarm", "rightforearm", "rightarm2", "rarm2" -> "right_forearm";
            case "leftfrontarm", "leftforearm", "leftarm2", "larm2" -> "left_forearm";
            case "rightfrontleg", "rightforeleg", "rightleg2", "rleg2" -> "right_lower_leg";
            case "leftfrontleg", "leftforeleg", "leftleg2", "lleg2" -> "left_lower_leg";
            default -> rawName == null ? "" : rawName;
        };
    }

    private static BodyBounds captureCubeBounds(Matrix4f pose, ModelPart.Cube cube) {
        if (cube == null) {
            return null;
        }
        BoundsAccumulator bounds = new BoundsAccumulator();
        float[] xs = {cube.minX / 16.0F, cube.maxX / 16.0F};
        float[] ys = {cube.minY / 16.0F, cube.maxY / 16.0F};
        float[] zs = {cube.minZ / 16.0F, cube.maxZ / 16.0F};
        for (float x : xs) {
            for (float y : ys) {
                for (float z : zs) {
                    bounds.include(transformPoint(pose, x, y, z));
                }
            }
        }
        return bounds.toBounds().orElse(null);
    }

    private static SkeletonVec3 transformPoint(Matrix4f pose, float x, float y, float z) {
        Vector4f vector = new Vector4f(x, y, z, 1.0F);
        vector.mul(pose);
        return new SkeletonVec3(vector.x(), vector.y(), vector.z());
    }

    public record Capture(
            SourceRigSnapshot snapshot,
            Map<String, ModelPart> sourceNodes,
            List<CubeEntry> cubes) {
        public Capture {
            Objects.requireNonNull(snapshot, "snapshot");
            sourceNodes = Map.copyOf(sourceNodes);
            cubes = List.copyOf(cubes);
        }
    }

    public record CubeEntry(
            String nodeId,
            List<String> path,
            ModelPart.Cube cube,
            Matrix4f pose,
            Matrix3f normal,
            boolean attachment) {
        public CubeEntry {
            Objects.requireNonNull(nodeId, "nodeId");
            path = List.copyOf(path);
            Objects.requireNonNull(cube, "cube");
            Objects.requireNonNull(pose, "pose");
            Objects.requireNonNull(normal, "normal");
        }
    }

    private record PartState(PartPose pose, boolean visible, boolean skipDraw) {
    }

    private static final class BoundsAccumulator {
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float minZ = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;
        private float maxZ = Float.NEGATIVE_INFINITY;
        private boolean any;

        void include(SkeletonVec3 point) {
            any = true;
            minX = Math.min(minX, point.x());
            minY = Math.min(minY, point.y());
            minZ = Math.min(minZ, point.z());
            maxX = Math.max(maxX, point.x());
            maxY = Math.max(maxY, point.y());
            maxZ = Math.max(maxZ, point.z());
        }

        void include(BodyBounds bounds) {
            include(bounds.min());
            include(bounds.max());
        }

        Optional<BodyBounds> toBounds() {
            if (!any) {
                return Optional.empty();
            }
            return Optional.of(new BodyBounds(
                    new SkeletonVec3(minX, minY, minZ),
                    new SkeletonVec3(maxX, maxY, maxZ)
            ));
        }
    }

    private ModelPartSourceRigAdapter() {
    }
}
