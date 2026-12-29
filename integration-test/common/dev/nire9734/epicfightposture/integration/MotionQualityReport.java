package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;

import java.io.IOException;
import java.io.Writer;
import java.util.*;

/** Local diagnostic evidence for an already fitted artifact. No quality/admission policy. */
final class MotionQualityReport {
    private static final Vec3[] AXES = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
    private static final double PROBE_RADIANS = Math.PI / 6;
    private static final double EPS = 1e-8;
    private static final double PROBE_TOLERANCE_BLOCKS = 1e-5;
    private static final CommonBodyRigBuilder.RootTransferMode ROOT_MODE =
        CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET;

    private final Writer output;
    private final String pair;
    private final Mesh mesh;
    private final Rig rig;
    private final Map<String, Region> regions = new LinkedHashMap<>();

    private record Triangle(int a, int b, int c) {}
    private record Connection(int a, int b, String parent, double bindGap) {}
    private static final class Region {
        final Set<Integer> vertices = new LinkedHashSet<>();
        final List<Triangle> triangles = new ArrayList<>();
        double extent;
        Connection connection;
    }
    private record Peak(double value, int frame, double time, int witness) {}
    record Response(double expectedRms, double observedRms, double residualRms, Double signedGain) {
        String finding() {
            if (residualRms <= PROBE_TOLERANCE_BLOCKS) return "within_tolerance";
            if (signedGain == null) return "unexpected_motion";
            if (signedGain < 0) return "opposed_motion";
            if (signedGain < 0.1) return "missing_motion";
            return "axis_or_pivot_residual";
        }
    }

    MotionQualityReport(Writer output, String pair, Mesh mesh) {
        this.output = output;
        this.pair = pair;
        this.mesh = mesh;
        rig = mesh.rig();
        for (var face : mesh.faces()) {
            String owner = face.ownerJoint().value().orElse("");
            Region region = regions.computeIfAbsent(owner, id -> new Region());
            var indices = face.indices();
            region.vertices.addAll(indices);
            for (int i = 1; i + 1 < indices.size(); i++) {
                region.triangles.add(new Triangle(indices.get(0), indices.get(i), indices.get(i + 1)));
            }
        }
        regions.forEach((id, region) -> {
            var first = bindPoint(region.vertices.iterator().next());
            for (int v : region.vertices) region.extent = Math.max(region.extent, bindPoint(v).subtract(first).length());
            var joint = rig.byId().get(id);
            if (joint == null) return;
            String parent = joint.parentId().orElse(null);
            while (parent != null && !regions.containsKey(parent)) {
                parent = rig.byId().get(parent).parentId().orElse(null);
            }
            if (parent != null) region.connection = nearest(region, parent);
        });
    }

    private Vec3 bindPoint(int index) {
        return mesh.vertices().get(index).position();
    }

    private Connection nearest(Region region, String parent) {
        Connection closest = null;
        for (int a : region.vertices) {
            for (int b : regions.get(parent).vertices) {
                double distance = bindPoint(a).subtract(bindPoint(b)).length();
                if (closest == null || distance < closest.bindGap) closest = new Connection(a, b, parent, distance);
                if (distance == 0) return closest;
            }
        }
        return closest;
    }

    private static boolean inSubtree(Rig rig, String root, String joint) {
        for (String id = joint; id != null; id = rig.byId().get(id).parentId().orElse(null)) {
            if (id.equals(root)) return true;
        }
        return false;
    }

    static AffineTransform rotationAbout(Vec3 axis, double angle, Vec3 pivot) {
        var rotation = Quaternion.axisAngle(axis, angle).rotationMatrix();
        return AffineTransform.fromColumns(rotation.columnX(), rotation.columnY(), rotation.columnZ(),
            pivot.subtract(rotation.transformDirection(pivot)));
    }

    void probe(Rig source, ModelSnapshot original, ReferenceRigFitter.FittedArtifact fit) throws IOException {
        probe(source, original, fit.sourceToTargetPart(), pose -> transfer(fit, pose));
    }

    void probe(Rig source, ModelSnapshot original, Map<String, String> bindings,
               java.util.function.UnaryOperator<Pose> transfer) throws IOException {
        var sourceBind = Pose.bind(source);
        var baseline = transfer.apply(sourceBind);
        var baseVertices = CpuSkinner.deform(mesh, baseline).vertices();
        for (String joint : source.parentFirst()) {
            String mapped = bindings.get(joint);
            if (mapped != null && original.rig().byId().containsKey(mapped)) {
                var fittedPivot = rig.modelBind().get(joint).translation();
                var targetPivot = original.rig().modelBind().get(mapped).translation();
                String authoredParent = original.rig().byId().get(mapped).parentId().orElse(null);
                String sourceAncestor = source.byId().get(joint).parentId().orElse(null);
                while (sourceAncestor != null && !bindings.containsKey(sourceAncestor)) {
                    sourceAncestor = source.byId().get(sourceAncestor).parentId().orElse(null);
                }
                String targetOfAncestor = bindings.get(Objects.toString(sourceAncestor, ""));
                Region region = regions.get(joint);
                double bindSkinSquare = 0;
                if (region != null) {
                    for (int index : region.vertices) {
                        var shift = baseVertices.get(index).position().subtract(bindPoint(index));
                        bindSkinSquare += shift.dot(shift);
                    }
                }
                write("binding", "joint", joint, "sourceName", source.byId().get(joint).name(),
                    "targetRegion", mapped, "targetName", original.rig().byId().get(mapped).name(),
                    "fittedPivotOffsetBlocks", fittedPivot.subtract(targetPivot).length(),
                    "authoredParent", authoredParent, "mappedSourceAncestor", sourceAncestor,
                    "targetOfAncestor", targetOfAncestor, "targetUnderMappedAncestor",
                    targetOfAncestor == null ? null : inSubtree(original.rig(), targetOfAncestor, mapped),
                    "hasDirectFittedFaces", region != null, "sourceBindSkinRmsBlocks",
                    region == null ? null : Math.sqrt(bindSkinSquare / region.vertices.size()));
            }
            // Perturb one local joint using a canonical model axis through its bind pivot.
            // Premultiplying its entire model-space subtree holds all descendant locals fixed.
            for (int axis = 0; axis < AXES.length; axis++) {
                var sourceRotation = rotationAbout(AXES[axis], PROBE_RADIANS, source.modelBind().get(joint).translation());
                var model = new LinkedHashMap<>(sourceBind.model());
                model.replaceAll((id, matrix) -> inSubtree(source, joint, id) ? sourceRotation.multiply(matrix) : matrix);
                var pose = transfer.apply(Pose.fromModel(source, model));
                var actual = CpuSkinner.deform(mesh, pose).vertices();
                var expectedRotation = rotationAbout(AXES[axis], PROBE_RADIANS, baseline.model().get(joint).translation());
                Set<String> moving = new HashSet<>();
                for (String id : rig.parentFirst()) if (inSubtree(rig, joint, id)) moving.add(id);
                for (var entry : regions.entrySet()) {
                    var response = response(entry.getValue().vertices, baseVertices, actual,
                        vertex -> expectedPosition(vertex, baseline, expectedRotation, moving));
                    if (response.expectedRms > PROBE_TOLERANCE_BLOCKS || response.residualRms > PROBE_TOLERANCE_BLOCKS) {
                        write("probe", "joint", joint, "axis", "XYZ".substring(axis, axis + 1), "angleRad", PROBE_RADIANS,
                            "region", entry.getKey(), "expectedRmsBlocks", response.expectedRms,
                            "observedRmsBlocks", response.observedRms, "residualRmsBlocks", response.residualRms,
                            "signedGain", response.signedGain, "finding", response.finding());
                    }
                }
            }
        }
    }

    private Vec3 expectedPosition(int index, Pose baseline, AffineTransform rotation, Set<String> moving) {
        var result = Vec3.ZERO;
        double sum = 0;
        for (var influence : mesh.vertices().get(index).skin().influences()) {
            String id = influence.jointId();
            var point = baseline.model().get(id).transformPoint(rig.inverseModelBind().get(id).transformPoint(bindPoint(index)));
            if (moving.contains(id)) point = rotation.transformPoint(point);
            result = result.add(point.scale(influence.weight()));
            sum += influence.weight();
        }
        return result.scale(1 / sum);
    }

    static Response response(Collection<Integer> indices, List<CpuSkinner.Vertex> baseline, List<CpuSkinner.Vertex> actual,
                             java.util.function.IntFunction<Vec3> expected) {
        double reference = 0, observed = 0, residual = 0, projection = 0;
        for (int index : indices) {
            Vec3 base = baseline.get(index).position();
            var expectedDelta = expected.apply(index).subtract(base);
            var actualDelta = actual.get(index).position().subtract(base);
            var error = actualDelta.subtract(expectedDelta);
            reference += expectedDelta.dot(expectedDelta);
            observed += actualDelta.dot(actualDelta);
            residual += error.dot(error);
            projection += actualDelta.dot(expectedDelta);
        }
        double expectedRms = Math.sqrt(reference / indices.size());
        return new Response(expectedRms, Math.sqrt(observed / indices.size()), Math.sqrt(residual / indices.size()),
            expectedRms <= PROBE_TOLERANCE_BLOCKS ? null : projection / reference);
    }

    static Pose transfer(ReferenceRigFitter.FittedArtifact fit, Pose sourcePose) {
        return ReferenceRigFitter.applySourcePose(fit.fittedRig(), sourcePose.rig(), sourcePose,
            fit.sourceMotionRoot(), ROOT_MODE, fit.localTransScale(), fit.bindAlignRotations());
    }

    Clip clip(String label) {
        return new Clip(label);
    }

    final class Clip {
        private final String label;
        private final Map<String, Vec3> previousCentroids = new HashMap<>();
        private final Map<String, Vec3> previousVelocities = new HashMap<>();
        private final Map<String, Map<String, Peak>> peaksByRegion = new LinkedHashMap<>();
        private final Map<String, AffineTransform> previousLocals = new HashMap<>();
        private final Map<String, Map<String, Peak>> peaksByJoint = new LinkedHashMap<>();
        private final Map<String, AffineTransform> bindLocal = new LinkedHashMap<>();
        private double previousTime;
        private boolean hasPrevious;

        Clip(String label) {
            this.label = label;
            for (var joint : rig.joints()) bindLocal.put(joint.id(), joint.localBind().inverse());
        }

        void sample(int frame, double time, Pose pose) {
            if (!Double.isFinite(time) || (hasPrevious && time <= previousTime)) {
                throw new IllegalArgumentException("sample times must be finite and strictly increasing");
            }
            var posed = CpuSkinner.deform(mesh, pose).vertices();
            pose.local().forEach((id, current) -> {
                var peaks = peaksByJoint.computeIfAbsent(id, key -> new LinkedHashMap<>());
                var bind = rig.byId().get(id).localBind();
                double excursion = current.translation().subtract(bind.translation()).length();
                peak(peaks, "localTranslationBlocks", excursion, frame, time, -1);
                double span = bind.translation().length();
                if (rig.byId().get(id).parentId().isPresent() && span > EPS) {
                    peak(peaks, "localTranslationBindSpans", excursion / span, frame, time, -1);
                }
                var delta = current.multiply(bindLocal.get(id));
                peak(peaks, "localBasisChord", basisChord(delta, AffineTransform.IDENTITY), frame, time, -1);
                var previous = previousLocals.put(id, delta);
                if (previous != null) {
                    peak(peaks, "localBasisStepChord", basisChord(delta, previous), frame, time, -1);
                }
            });
            regions.forEach((id, region) -> {
                var peaks = peaksByRegion.computeIfAbsent(id, key -> new LinkedHashMap<>());
                var centroid = Vec3.ZERO;
                for (int index : region.vertices) centroid = centroid.add(posed.get(index).position());
                centroid = centroid.scale(1.0 / region.vertices.size());
                var previous = previousCentroids.put(id, centroid);
                if (previous != null && region.extent > EPS) {
                    var velocity = centroid.subtract(previous).scale(1 / (time - previousTime));
                    var previousVelocity = previousVelocities.put(id, velocity);
                    if (previousVelocity != null) {
                        peak(peaks, "centroidVelocityJumpExtentsPerSecond",
                            velocity.subtract(previousVelocity).length() / region.extent, frame, time, -1);
                    }
                }
                Connection connection = region.connection;
                if (connection != null) {
                    double gap = posed.get(connection.a).position().subtract(posed.get(connection.b).position()).length();
                    peak(peaks, "connectionGrowthBlocks", Math.max(0, gap - connection.bindGap), frame, time, connection.a);
                }
                for (var triangle : region.triangles) {
                    Vec3 a = bindPoint(triangle.a), b = bindPoint(triangle.b), c = bindPoint(triangle.c);
                    Vec3 p = posed.get(triangle.a).position(), q = posed.get(triangle.b).position(), r = posed.get(triangle.c).position();
                    edge(peaks, a, b, p, q, frame, time, triangle.a);
                    edge(peaks, b, c, q, r, frame, time, triangle.b);
                    edge(peaks, c, a, r, p, frame, time, triangle.c);
                    double area = b.subtract(a).cross(c.subtract(a)).length();
                    if (area > EPS * EPS) {
                        double ratio = q.subtract(p).cross(r.subtract(p)).length() / area;
                        peak(peaks, "areaRatioDeparture", Math.abs(ratio - 1), frame, time, triangle.a);
                    }
                }
            });
            hasPrevious = true;
            previousTime = time;
        }

        void finish() throws IOException {
            for (var entry : peaksByJoint.entrySet()) {
                for (var metric : entry.getValue().entrySet()) {
                    Peak value = metric.getValue();
                    write("joint_peak", "clip", label, "joint", entry.getKey(),
                        "metric", metric.getKey(), "value", value.value, "frame", value.frame, "timeSeconds", value.time);
                }
            }
            for (var entry : peaksByRegion.entrySet()) {
                var region = regions.get(entry.getKey());
                for (var metric : entry.getValue().entrySet()) {
                    Peak value = metric.getValue();
                    Connection seam = metric.getKey().equals("connectionGrowthBlocks") ? region.connection : null;
                    write("clip_peak", "clip", label, "region", entry.getKey(), "metric", metric.getKey(),
                        "value", value.value, "frame", value.frame, "timeSeconds", value.time,
                        "vertex", value.witness < 0 ? null : value.witness,
                        "neighbor", seam == null ? null : seam.parent, "bindGapBlocks", seam == null ? null : seam.bindGap,
                        "neighborVertex", seam == null ? null : seam.b, "interpretation", "review_with_reference");
                }
            }
        }
    }

    // Basis chord measures changes in orientation and affine stretch without assuming a pure rotation.
    private static double basisChord(AffineTransform a, AffineTransform b) {
        return Math.max(a.columnX().subtract(b.columnX()).length(),
            Math.max(a.columnY().subtract(b.columnY()).length(), a.columnZ().subtract(b.columnZ()).length()));
    }

    private static void edge(Map<String, Peak> peaks, Vec3 a, Vec3 b, Vec3 p, Vec3 q, int frame, double time, int vertex) {
        double length = a.subtract(b).length();
        if (length > EPS) {
            peak(peaks, "edgeRatioDeparture", Math.abs(p.subtract(q).length() / length - 1), frame, time, vertex);
        }
    }

    private static void peak(Map<String, Peak> peaks, String key, double value, int frame, double time, int witness) {
        Peak previous = peaks.get(key);
        if (previous == null || value > previous.value) peaks.put(key, new Peak(value, frame, time, witness));
    }

    private void write(String kind, Object... fields) throws IOException {
        var json = new StringBuilder("{\"schema\":1,\"pair\":").append(jsonString(pair))
            .append(",\"kind\":").append(jsonString(kind));
        for (int i = 0; i < fields.length; i += 2) {
            Object value = fields[i + 1];
            if (value instanceof Double number && !Double.isFinite(number)) {
                throw new IllegalArgumentException("nonfinite diagnostic value");
            }
            json.append(',').append(jsonString((String) fields[i])).append(':')
                .append(value instanceof String string ? jsonString(string) : value);
        }
        output.write(json.append("}\n").toString());
    }

    private static String jsonString(String value) {
        var result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '"' || ch == '\\') result.append('\\');
            if (ch < 0x20) result.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
            else result.append(ch);
        }
        return result.append('"').toString();
    }
}
