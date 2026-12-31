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
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.model.armature.HumanoidArmature;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Production D-mode {@link HumanoidArmature} executing {@link PoseRetargeting#REFERENCE_FIT}
 * as the single pose evaluation path for both client rendering (body mesh, extra
 * render layers, attachments) and server/client Multipart joint following.
 *
 * <p>Because {@link yesman.epicfight.client.renderer.patched.entity.PatchedEntityRenderer#setArmaturePose}
 * calls {@link #setPose(Pose)} and Multipart bridges call
 * {@link #getPoseAsTransformMatrix(Pose, boolean)}, both paths share identical
 * retargeted matrices with zero extra packets and zero double-application: source
 * poses are always evaluated directly from immutable canonical BIPED bind locals.</p>
 */
public final class RetargetingHumanoidArmature extends HumanoidArmature {
    private static final Logger LOGGER = LoggerFactory.getLogger(RetargetingHumanoidArmature.class);
    private static final float SCALE_EPS = 1.0E-4F;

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
        int rootId = canonicalSource.rootJoint.getId();
        for (int i = 0; i < n; i++) {
            Joint cj = canonById[i];
            if (cj == null) {
                throw new IllegalArgumentException("Canonical armature missing joint id " + i);
            }
            names[i] = cj.getName();
            srcLocals.add(toAffine(cj.getLocalTransform()));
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

        // Match the visually approved 4-way preview contract:
        // ROTATION_AND_VERTICAL_OFFSET + uniform rootHeightRatio local translation scaling.
        double scale = PoseRetargeting.rootHeightRatio(sourceBind, targetBind);
        RetargetOptions options = RetargetOptions.uniformScale(
                RootTransferMode.ROTATION_AND_VERTICAL_OFFSET, scale);

        OpenMatrix4f[] invBind = new OpenMatrix4f[n];
        for (int i = 0; i < n; i++) {
            invBind[i] = toOpenMatrix(targetBind.inverseBindModel().get(i));
        }

        SharedRetargetState state = new SharedRetargetState(
                name,
                n,
                canonById,
                names,
                targetBind.parentFirstOrder(),
                sourceBind,
                targetBind,
                options,
                invBind,
                new AtomicBoolean(false)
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
     * BIPED bind locals through {@link PoseRetargeting#REFERENCE_FIT}.
     */
    private OpenMatrix4f[] evaluateMatrices(Pose pose, boolean bindOrigin) {
        int n = state.jointCount;
        Pose safePose = pose == null ? Pose.EMPTY_POSE : pose;
        OpenMatrix4f[] sourceOpen = new OpenMatrix4f[n];
        OpenMatrix4f identity = new OpenMatrix4f();

        for (int id : state.parentFirstOrder) {
            Joint cj = state.canonicalJoints[id];
            int p = state.sourceBind.parentOf(id);
            OpenMatrix4f parentMat = p < 0 ? identity : sourceOpen[p];
            sourceOpen[id] = safePose.orElseEmpty(state.jointNames[id])
                    .getAnimationBoundMatrix(cj, parentMat);
        }

        List<AffineMat3x4> sourceModels = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            sourceModels.add(toAffine(sourceOpen[i]));
        }

        List<AffineMat3x4> targetModels;
        try {
            RetargetPose retargeted = PoseRetargeting.REFERENCE_FIT.retarget(
                    state.sourceBind, sourceModels, state.targetBind, state.options);
            targetModels = retargeted.modelTransforms();
        } catch (RuntimeException failure) {
            if (state.warnedInvalidPose.compareAndSet(false, true)) {
                LOGGER.warn("EFPI RETARGET fell back to Bind Pose on '{}' due to invalid pose matrix: {}",
                        state.name, failure.getMessage());
            }
            targetModels = state.targetBind.bindModel();
        }

        OpenMatrix4f[] out = new OpenMatrix4f[n];
        for (int i = 0; i < n; i++) {
            OpenMatrix4f model = toOpenMatrix(targetModels.get(i));
            // Preserve explicit positive finite local scale overrides (e.g. baby head 1.25x).
            JointTransform jt = safePose.orElseEmpty(state.jointNames[i]);
            Vec3f sc = jt.scale();
            if (sc != null && isPositiveNonUnitScale(sc.x, sc.y, sc.z)) {
                model.m00 *= sc.x; model.m01 *= sc.x; model.m02 *= sc.x;
                model.m10 *= sc.y; model.m11 *= sc.y; model.m12 *= sc.y;
                model.m20 *= sc.z; model.m21 *= sc.z; model.m22 *= sc.z;
            }
            if (bindOrigin) {
                OpenMatrix4f.mul(model, state.invBindMatrices[i], model);
            }
            out[i] = model;
        }
        return out;
    }

    private static boolean isPositiveNonUnitScale(float sx, float sy, float sz) {
        if (!Float.isFinite(sx) || !Float.isFinite(sy) || !Float.isFinite(sz)) {
            return false;
        }
        if (sx <= 0.0F || sy <= 0.0F || sz <= 0.0F) {
            return false;
        }
        return Math.abs(sx - 1.0F) > SCALE_EPS
                || Math.abs(sy - 1.0F) > SCALE_EPS
                || Math.abs(sz - 1.0F) > SCALE_EPS;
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
            BindRig targetBind,
            RetargetOptions options,
            OpenMatrix4f[] invBindMatrices,
            AtomicBoolean warnedInvalidPose
    ) {}
}
