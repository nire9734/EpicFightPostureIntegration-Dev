package dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.AffineMat3x4;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.PoseRetargeting;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.BindRig;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetOptions;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetPose;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RootTransferMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Production D-mode {@link HumanoidArmature} executing {@link PoseRetargeting#REFERENCE_FIT}
 * as the single pose evaluation path for both client rendering (body mesh, extra
 * render layers, attachments) and server/client Multipart joint following.
 *
 * <p>C-01: When any joint carries a non-unit local linear scale (including
 * {@code front_result} overrides such as baby head {@code 1.25x} scale, uniform
 * or non-uniform scaling), the local scale/stretch factor {@code U_local} is
 * extracted relative to the parent's canonical matrix, stripped before
 * {@link PoseRetargeting#REFERENCE_FIT}, and then re-applied hierarchically in
 * parent-first order so child pivots and auxiliary joints inherit parent scale
 * identically to Epic Fight with zero double-application.</p>
 *
 * <p>C-02: The entire evaluation pipeline (canonical pose evaluation, matrix
 * conversion, inversion, polar factoring, retargeting, scale propagation, and
 * output finiteness check) fails closed to a clean finite Bind Pose without
 * re-applying any scale, logs at most once per cooldown window, and recovers
 * automatically on the next valid pose.</p>
 */
public final class RetargetingHumanoidArmature extends HumanoidArmature {
    private static final Logger LOGGER = LoggerFactory.getLogger(RetargetingHumanoidArmature.class);
    /**
     * Ignores tiny float32 orthonormalization noise in authored EF/CE clips
     * (observed up to ~9.3e-4) while preserving all real authored/runtime
     * joint scales (e.g. 1.05x, 1.25x baby head, 0.5x, 2.0x).
     */
    private static final double SCALE_EPS = 1.0E-3;
    private static final long WARN_COOLDOWN_NANOS = 60_000_000_000L;

    private final SharedRetargetState state;

    private RetargetingHumanoidArmature(
            String name,
            int jointCount,
            Joint rootJoint,
            Map<String, Joint> jointByName,
            SharedRetargetState state) {
        super(name, jointCount, rootJoint, jointByName);
        this.state = Objects.requireNonNull(state, "state");
        this.bakeOriginMatrices();
    }

    static RetargetingHumanoidArmature create(
            String name,
            Joint targetRoot,
            Map<String, Joint> targetJoints,
            HumanoidArmature canonicalSource) {
        Objects.requireNonNull(canonicalSource, "canonicalSource");
        int n = canonicalSource.getJointNumber();
        Joint[] canonById = new Joint[n];
        int[] parents = new int[n];
        Arrays.fill(parents, -1);
        indexHierarchy(canonicalSource.rootJoint, -1, canonById, parents);

        String[] names = new String[n];
        List<AffineMat3x4> srcLocals = new ArrayList<>(n);
        AffineMat3x4[] srcInvLocals = new AffineMat3x4[n];
        int rootId = canonicalSource.rootJoint.getId();
        for (int i = 0; i < n; i++) {
            Joint cj = canonById[i];
            if (cj == null) {
                throw new IllegalArgumentException("Canonical armature missing joint id " + i);
            }
            names[i] = cj.getName();
            AffineMat3x4 loc = toAffine(cj.getLocalTransform());
            srcLocals.add(loc);
            srcInvLocals[i] = loc.inverse();
        }
        BindRig sourceBind = BindRig.fromLocal("canonical_biped", List.of(names), parents, srcLocals, rootId);

        Joint[] tgtById = new Joint[n];
        int[] tgtParents = new int[n];
        Arrays.fill(tgtParents, -1);
        indexHierarchy(targetRoot, -1, tgtById, tgtParents);
        List<AffineMat3x4> tgtLocals = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Joint tj = tgtById[i];
            if (tj == null) {
                throw new IllegalArgumentException("Target armature missing joint id " + i);
            }
            tgtLocals.add(toAffine(tj.getLocalTransform()));
        }
        BindRig targetBind = BindRig.fromLocal(name, List.of(names), tgtParents, tgtLocals, targetRoot.getId());

        double scale = PoseRetargeting.rootHeightRatio(sourceBind, targetBind);
        RetargetOptions options = RetargetOptions.uniformScale(
                RootTransferMode.ROTATION_AND_VERTICAL_OFFSET, scale);

        OpenMatrix4f[] invBind = new OpenMatrix4f[n];
        OpenMatrix4f[] bindModelOpen = new OpenMatrix4f[n];
        for (int i = 0; i < n; i++) {
            invBind[i] = toOpenMatrix(targetBind.inverseBindModel().get(i));
            bindModelOpen[i] = toOpenMatrix(targetBind.bindModel().get(i));
        }

        SharedRetargetState state = new SharedRetargetState(
                name,
                n,
                canonById,
                names,
                targetBind.parentFirstOrder(),
                sourceBind,
                srcInvLocals,
                targetBind,
                options,
                invBind,
                bindModelOpen,
                new AtomicLong(Long.MIN_VALUE),
                new AtomicInteger(0)
        );
        return new RetargetingHumanoidArmature(name, n, targetRoot, targetJoints, state);
    }

    @Override
    public void setPose(Pose pose) {
        OpenMatrix4f[] dst = this.getPoseMatrices();
        OpenMatrix4f[] models = evaluateMatrices(pose, false);
        System.arraycopy(models, 0, dst, 0, Math.min(dst.length, models.length));
    }

    @Override
    public OpenMatrix4f[] getPoseAsTransformMatrix(Pose pose, boolean bindOrigin) {
        return evaluateMatrices(pose, bindOrigin);
    }

    @Override
    public OpenMatrix4f getBoundTransformByJointIndex(Pose pose, Joint.AccessTicket accessTicket) {
        Joint target = this.rootJoint;
        while (accessTicket != null && accessTicket.hasNext()) {
            target = accessTicket.next();
        }
        int id = target.getId();
        OpenMatrix4f[] models = evaluateMatrices(pose, false);
        return (id >= 0 && id < models.length && models[id] != null)
                ? models[id]
                : new OpenMatrix4f();
    }

    @Override
    public Armature deepCopy() {
        Map<String, Joint> copiedJoints = new LinkedHashMap<>();
        Joint copiedRoot = copyJointTree(this.rootJoint, copiedJoints);
        return new RetargetingHumanoidArmature(
                state.name,
                state.jointCount,
                copiedRoot,
                copiedJoints,
                state
        );
    }

    /**
     * Thread-safe evaluation of {@code pose} directly from immutable canonical
     * BIPED bind locals through {@link PoseRetargeting#REFERENCE_FIT}, with
     * hierarchical scale propagation (C-01) and fail-closed Bind Pose fallback
     * (C-02).
     */
    private OpenMatrix4f[] evaluateMatrices(Pose pose, boolean bindOrigin) {
        // C-04 fast path: empty/bind pose returns precomputed Bind Pose directly.
        if (pose == null || pose == Pose.EMPTY_POSE || pose.getJointTransformData().isEmpty()) {
            return copyBindFallback(bindOrigin);
        }

        int n = state.jointCount;
        try {
            OpenMatrix4f[] sourceOpen = new OpenMatrix4f[n];
            AffineMat3x4[] sourceModelsArr = new AffineMat3x4[n];
            OpenMatrix4f identity = new OpenMatrix4f();

            for (int id : state.parentFirstOrder) {
                Joint cj = state.canonicalJoints[id];
                int p = state.sourceBind.parentOf(id);
                OpenMatrix4f parentMat = p < 0 ? identity : sourceOpen[p];
                OpenMatrix4f evaluated = pose.orElseEmpty(state.jointNames[id])
                        .getAnimationBoundMatrix(cj, parentMat);
                if (!isFinite(evaluated)) {
                    throw new IllegalArgumentException(
                            "Non-finite canonical pose matrix at joint " + state.jointNames[id]);
                }
                sourceOpen[id] = evaluated;
                sourceModelsArr[id] = toAffine(evaluated);
            }

            // C-04 optimization: check model-space matrices directly first (zero matrix
            // inversions on standard rigid poses, since canonical bind locals are rigid).
            boolean hasAnyScale = false;
            for (int id : state.parentFirstOrder) {
                if (hasNonUnitLinearScale(sourceModelsArr[id])) {
                    hasAnyScale = true;
                    break;
                }
            }

            List<AffineMat3x4> targetModels;
            if (!hasAnyScale) {
                // Standard rigid animation path: exact approved D-mode output.
                RetargetPose retargeted = PoseRetargeting.REFERENCE_FIT.retarget(
                        state.sourceBind, List.of(sourceModelsArr), state.targetBind, state.options);
                targetModels = retargeted.modelTransforms();
            } else {
                // C-01 hierarchical scale path:
                // 1) Extract local delta relative to parent & strip local stretch U_local.
                // 2) Retarget pure rigid poses with REFERENCE_FIT.
                // 3) Re-apply U_local hierarchically so child pivots and auxiliary joints
                //    inherit parent scale identically to Epic Fight with zero double-application.
                AffineMat3x4[] localStretch = new AffineMat3x4[n];
                AffineMat3x4[] rigidSource = new AffineMat3x4[n];
                for (int id : state.parentFirstOrder) {
                    int p = state.sourceBind.parentOf(id);
                    AffineMat3x4 localCur = p < 0
                            ? sourceModelsArr[id]
                            : sourceModelsArr[p].inverse().multiply(sourceModelsArr[id]);
                    AffineMat3x4 delta = state.sourceInvLocals[id].multiply(localCur);
                    AffineMat3x4 lin = delta.linearOnly();
                    AffineMat3x4.PolarFactor pf = lin.factorPolar();
                    AffineMat3x4 rLocal = pf.rotation();
                    localStretch[id] = rLocal.transposeLinear().multiply(lin);
                    AffineMat3x4 rigidLocalDelta = rLocal.withTranslation(delta.tx(), delta.ty(), delta.tz());
                    AffineMat3x4 rigidLocal = state.sourceBind.bindLocal().get(id).multiply(rigidLocalDelta);
                    rigidSource[id] = p < 0 ? rigidLocal : rigidSource[p].multiply(rigidLocal);
                }

                RetargetPose rigidRetargeted = PoseRetargeting.REFERENCE_FIT.retarget(
                        state.sourceBind, List.of(rigidSource), state.targetBind, state.options);
                List<AffineMat3x4> rigidTargets = rigidRetargeted.modelTransforms();

                AffineMat3x4[] finalTargets = new AffineMat3x4[n];
                for (int id : state.parentFirstOrder) {
                    int p = state.targetBind.parentOf(id);
                    AffineMat3x4 rigidLocal = p < 0
                            ? rigidTargets.get(id)
                            : rigidTargets.get(p).inverse().multiply(rigidTargets.get(id));
                    AffineMat3x4 scaledLocal = rigidLocal.multiply(localStretch[id]);
                    finalTargets[id] = p < 0 ? scaledLocal : finalTargets[p].multiply(scaledLocal);
                }
                targetModels = List.of(finalTargets);
            }

            OpenMatrix4f[] out = new OpenMatrix4f[n];
            for (int i = 0; i < n; i++) {
                OpenMatrix4f model = toOpenMatrix(targetModels.get(i));
                if (bindOrigin) {
                    OpenMatrix4f.mul(model, state.invBindMatrices[i], model);
                }
                if (!isFinite(model)) {
                    throw new IllegalArgumentException(
                            "Non-finite output matrix at joint " + state.jointNames[i]);
                }
                out[i] = model;
            }
            return out;
        } catch (RuntimeException failure) {
            warnRateLimited(failure);
            // C-02: clean finite Bind Pose fallback; never re-apply any scale afterward.
            return copyBindFallback(bindOrigin);
        }
    }

    private OpenMatrix4f[] copyBindFallback(boolean bindOrigin) {
        int n = state.jointCount;
        OpenMatrix4f[] out = new OpenMatrix4f[n];
        for (int i = 0; i < n; i++) {
            out[i] = bindOrigin ? new OpenMatrix4f() : new OpenMatrix4f(state.bindModelOpen[i]);
        }
        return out;
    }

    private void warnRateLimited(RuntimeException failure) {
        int suppressed = state.suppressedWarnings.incrementAndGet();
        long now = System.nanoTime();
        long prev = state.lastWarnNanos.get();
        boolean first = prev == Long.MIN_VALUE;
        if ((first || (now - prev) >= WARN_COOLDOWN_NANOS)
                && state.lastWarnNanos.compareAndSet(prev, now)) {
            int count = state.suppressedWarnings.getAndSet(0);
            LOGGER.warn("EFPI RETARGET fell back to Bind Pose on '{}' (occurrences={}): {}",
                    state.name, count, failure.getMessage());
        } else if (suppressed < 0) {
            state.suppressedWarnings.set(0);
        }
    }

    private static boolean hasNonUnitLinearScale(AffineMat3x4 m) {
        double c0x = m.m00(), c0y = m.m10(), c0z = m.m20();
        double c1x = m.m01(), c1y = m.m11(), c1z = m.m21();
        double c2x = m.m02(), c2y = m.m12(), c2z = m.m22();
        double l0 = Math.sqrt(c0x * c0x + c0y * c0y + c0z * c0z);
        double l1 = Math.sqrt(c1x * c1x + c1y * c1y + c1z * c1z);
        double l2 = Math.sqrt(c2x * c2x + c2y * c2y + c2z * c2z);
        if (Math.abs(l0 - 1.0) > SCALE_EPS
                || Math.abs(l1 - 1.0) > SCALE_EPS
                || Math.abs(l2 - 1.0) > SCALE_EPS) {
            return true;
        }
        double d01 = c0x * c1x + c0y * c1y + c0z * c1z;
        double d02 = c0x * c2x + c0y * c2y + c0z * c2z;
        double d12 = c1x * c2x + c1y * c2y + c1z * c2z;
        return Math.abs(d01) > SCALE_EPS || Math.abs(d02) > SCALE_EPS || Math.abs(d12) > SCALE_EPS;
    }

    private static boolean isFinite(OpenMatrix4f m) {
        return m != null
                && Float.isFinite(m.m00) && Float.isFinite(m.m01) && Float.isFinite(m.m02) && Float.isFinite(m.m03)
                && Float.isFinite(m.m10) && Float.isFinite(m.m11) && Float.isFinite(m.m12) && Float.isFinite(m.m13)
                && Float.isFinite(m.m20) && Float.isFinite(m.m21) && Float.isFinite(m.m22) && Float.isFinite(m.m23)
                && Float.isFinite(m.m30) && Float.isFinite(m.m31) && Float.isFinite(m.m32) && Float.isFinite(m.m33);
    }

    private static void indexHierarchy(Joint joint, int parentId, Joint[] byId, int[] parents) {
        int id = joint.getId();
        if (id < 0 || id >= byId.length || byId[id] != null) {
            throw new IllegalArgumentException("Invalid or duplicate joint id " + id + " (" + joint.getName() + ")");
        }
        byId[id] = joint;
        parents[id] = parentId;
        for (Joint child : joint.getSubJoints()) {
            indexHierarchy(child, id, byId, parents);
        }
    }

    private static Joint copyJointTree(Joint src, Map<String, Joint> map) {
        Joint copy = new Joint(src.getName(), src.getId(), new OpenMatrix4f(src.getLocalTransform()));
        map.put(copy.getName(), copy);
        for (Joint child : src.getSubJoints()) {
            copy.addSubJoints(copyJointTree(child, map));
        }
        return copy;
    }

    private static AffineMat3x4 toAffine(OpenMatrix4f m) {
        return new AffineMat3x4(
                m.m00, m.m10, m.m20, m.m30,
                m.m01, m.m11, m.m21, m.m31,
                m.m02, m.m12, m.m22, m.m32
        );
    }

    private static OpenMatrix4f toOpenMatrix(AffineMat3x4 m) {
        OpenMatrix4f o = new OpenMatrix4f();
        o.m00 = (float) m.m00(); o.m10 = (float) m.m01(); o.m20 = (float) m.m02(); o.m30 = (float) m.m03();
        o.m01 = (float) m.m10(); o.m11 = (float) m.m11(); o.m21 = (float) m.m12(); o.m31 = (float) m.m13();
        o.m02 = (float) m.m20(); o.m12 = (float) m.m21(); o.m22 = (float) m.m22(); o.m32 = (float) m.m23();
        o.m03 = 0.0F; o.m13 = 0.0F; o.m23 = 0.0F; o.m33 = 1.0F;
        return o;
    }

    private record SharedRetargetState(
            String name,
            int jointCount,
            Joint[] canonicalJoints,
            String[] jointNames,
            int[] parentFirstOrder,
            BindRig sourceBind,
            AffineMat3x4[] sourceInvLocals,
            BindRig targetBind,
            RetargetOptions options,
            OpenMatrix4f[] invBindMatrices,
            OpenMatrix4f[] bindModelOpen,
            AtomicLong lastWarnNanos,
            AtomicInteger suppressedWarnings
    ) {}
}
