package dev.nire9734.epicfightposture.compat.humanoid.retarget;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Shared framework-neutral I/O contract separating BIND (rig layout, joint
 * ownership, mesh subdivision, skin weights) from RETARGET (pose transfer from
 * a source rig onto a target BindRig).
 *
 * <p>Allows independent A/B/C/D evaluation without changing production Epic
 * Fight or Combat Evolution runtime paths.</p>
 */
public final class RigQualityContracts {
    private RigQualityContracts() {}

    public enum RootTransferMode {
        /** Keeps target root translation fixed at bind (safe default: zero entity drift). */
        ROTATION_ONLY,
        /** Transfers unscaled visual root delta (srcCur - srcBind) without ratio amplification. */
        ROTATION_AND_VISUAL_OFFSET
    }

    public enum ComparisonVariant {
        A_CURRENT_CURRENT("A: current BIND + current RETARGET"),
        B_CURRENT_NEW("B: current BIND + new RETARGET"),
        C_NEW_CURRENT("C: new BIND + current RETARGET"),
        D_NEW_NEW("D: new BIND + new RETARGET");

        private final String label;

        ComparisonVariant(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * Immutable output of BIND consumed independently by RETARGET.
     * Joint indices must be sorted in parent-first topological order (or
     * {@link #parentFirstOrder()} computes parent-first evaluation order).
     */
    public record BindRig(
            String id,
            List<String> jointNames,
            int[] parentIndices,
            List<AffineMat3x4> bindLocal,
            List<AffineMat3x4> bindModel,
            List<AffineMat3x4> inverseBindModel,
            int motionRootIndex
    ) {
        public BindRig {
            Objects.requireNonNull(id, "id");
            jointNames = List.copyOf(jointNames);
            parentIndices = parentIndices.clone();
            bindLocal = List.copyOf(bindLocal);
            bindModel = List.copyOf(bindModel);
            inverseBindModel = List.copyOf(inverseBindModel);
            int n = jointNames.size();
            if (parentIndices.length != n || bindLocal.size() != n
                    || bindModel.size() != n || inverseBindModel.size() != n) {
                throw new IllegalArgumentException("BindRig arrays must share identical joint count: " + n);
            }
            if (n == 0 || motionRootIndex < 0 || motionRootIndex >= n) {
                throw new IllegalArgumentException("Invalid motionRootIndex: " + motionRootIndex);
            }
        }

        public int jointCount() {
            return jointNames.size();
        }

        public static BindRig fromLocal(
                String id,
                List<String> jointNames,
                int[] parentIndices,
                List<AffineMat3x4> bindLocal,
                int motionRootIndex) {
            int n = jointNames.size();
            AffineMat3x4[] model = new AffineMat3x4[n];
            AffineMat3x4[] invModel = new AffineMat3x4[n];
            boolean[] computed = new boolean[n];
            for (int i = 0; i < n; i++) {
                computeModel(i, parentIndices, bindLocal, model, computed, new boolean[n]);
            }
            for (int i = 0; i < n; i++) {
                invModel[i] = model[i].inverse();
            }
            return new BindRig(id, jointNames, parentIndices, bindLocal,
                    List.of(model), List.of(invModel), motionRootIndex);
        }

        private static AffineMat3x4 computeModel(
                int i, int[] parents, List<AffineMat3x4> locals,
                AffineMat3x4[] model, boolean[] done, boolean[] visiting) {
            if (done[i]) {
                return model[i];
            }
            if (visiting[i]) {
                throw new IllegalArgumentException("Cycle detected in BindRig hierarchy at index " + i);
            }
            visiting[i] = true;
            int p = parents[i];
            AffineMat3x4 m = p < 0
                    ? locals.get(i)
                    : computeModel(p, parents, locals, model, done, visiting).multiply(locals.get(i));
            visiting[i] = false;
            done[i] = true;
            model[i] = m;
            return m;
        }

        public int[] parentFirstOrder() {
            int n = jointCount();
            int[] order = new int[n];
            boolean[] placed = new boolean[n];
            int cursor = 0;
            while (cursor < n) {
                boolean progressed = false;
                for (int i = 0; i < n; i++) {
                    if (placed[i]) {
                        continue;
                    }
                    int p = parentIndices[i];
                    if (p < 0 || placed[p]) {
                        order[cursor++] = i;
                        placed[i] = true;
                        progressed = true;
                    }
                }
                if (!progressed) {
                    throw new IllegalStateException("BindRig hierarchy contains a cycle or dangling parent");
                }
            }
            return order;
        }

        public int indexOf(String jointName) {
            return jointNames.indexOf(jointName);
        }
    }

    public record RetargetOptions(
            RootTransferMode rootMode,
            double localTransScaleX,
            double localTransScaleY,
            double localTransScaleZ,
            Map<String, AffineMat3x4> bindAlignRotations
    ) {
        public static final RetargetOptions DEFAULT_SAFE =
                new RetargetOptions(RootTransferMode.ROTATION_ONLY, 1.0, 1.0, 1.0, Map.of());

        public static final RetargetOptions IDENTITY_VISUAL =
                new RetargetOptions(RootTransferMode.ROTATION_AND_VISUAL_OFFSET, 1.0, 1.0, 1.0, Map.of());

        public RetargetOptions {
            Objects.requireNonNull(rootMode, "rootMode");
            bindAlignRotations = Map.copyOf(bindAlignRotations);
            if (!Double.isFinite(localTransScaleX) || !Double.isFinite(localTransScaleY)
                    || !Double.isFinite(localTransScaleZ)
                    || localTransScaleX < 0.0 || localTransScaleY < 0.0 || localTransScaleZ < 0.0) {
                throw new IllegalArgumentException("localTransScale must be finite and non-negative");
            }
        }

        public static RetargetOptions uniformScale(RootTransferMode mode, double scale) {
            return new RetargetOptions(mode, scale, scale, scale, Map.of());
        }
    }

    public record RetargetPose(
            List<AffineMat3x4> modelTransforms,
            List<AffineMat3x4> skinMatrices,
            double maxPolarDistortion,
            double maxScaleDeviation,
            double rootTranslationDelta,
            int preservedAuxiliaryJoints
    ) {
        public RetargetPose {
            modelTransforms = List.copyOf(modelTransforms);
            skinMatrices = List.copyOf(skinMatrices);
        }
    }

    @FunctionalInterface
    public interface PoseRetargeter {
        RetargetPose retarget(
                BindRig sourceBind,
                List<AffineMat3x4> sourceModelPose,
                BindRig targetBind,
                RetargetOptions options
        );
    }
}
