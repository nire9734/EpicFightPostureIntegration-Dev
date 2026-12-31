package dev.nire9734.epicfightposture.compat.humanoid.retarget;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.BindRig;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.PoseRetargeter;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetOptions;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetPose;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RootTransferMode;

import java.util.List;
import java.util.Objects;

/**
 * Side-by-side RETARGET implementations sharing {@link RigQualityContracts}:
 * <ul>
 *   <li>{@link #CURRENT}: baseline Epic Fight style local rotation/translation
 *       transfer relative to each target joint's bind transform.</li>
 *   <li>{@link #REFERENCE_FIT}: selective port of legacy 4.0.0
 *       {@code ReferenceRigFitter.applySourcePose()} using proper polar rotation
 *       extraction, unscaled visual root delta, and proportionally scaled
 *       non-root authored local translation deltas.</li>
 * </ul>
 *
 * <p>Opt-in evaluation code only; does not alter production EF/CE playback,
 * entity movement, combat events, or network synchronization.</p>
 */
public final class PoseRetargeting {
    private PoseRetargeting() {}

    /**
     * Baseline transfer (Method A/C): copies local rotation delta and raw
     * unscaled local translation delta directly into the target joint's parent
     * space.
     */
    public static final PoseRetargeter CURRENT = (sourceBind, sourceModelPose, targetBind, options) -> {
        validateInputs(sourceBind, sourceModelPose, targetBind, options);
        int n = targetBind.jointCount();
        AffineMat3x4[] outModel = new AffineMat3x4[n];
        AffineMat3x4[] outSkin = new AffineMat3x4[n];
        int[] order = targetBind.parentFirstOrder();
        int preservedAux = 0;

        for (int ti : order) {
            String name = targetBind.jointNames().get(ti);
            int si = sourceBind.indexOf(name);
            int tp = targetBind.parentIndices()[ti];
            AffineMat3x4 tLocalBind = targetBind.bindLocal().get(ti);

            if (si < 0) {
                // Unmatched auxiliary joint stays rigid relative to its parent.
                outModel[ti] = tp < 0 ? tLocalBind : outModel[tp].multiply(tLocalBind);
                outSkin[ti] = outModel[ti].multiply(targetBind.inverseBindModel().get(ti));
                preservedAux++;
                continue;
            }

            int sp = sourceBind.parentIndices()[si];
            AffineMat3x4 sLocalCur = sp < 0
                    ? sourceModelPose.get(si)
                    : sourceModelPose.get(sp).inverse().multiply(sourceModelPose.get(si));
            AffineMat3x4 sLocalBind = sourceBind.bindLocal().get(si);
            AffineMat3x4 sLocalDelta = sLocalBind.inverse().multiply(sLocalCur);

            // Baseline: apply raw local delta directly (no polar strip, no scale ratio).
            AffineMat3x4 tLocal;
            if (ti == targetBind.motionRootIndex()) {
                AffineMat3x4 composed = tLocalBind.multiply(sLocalDelta);
                tLocal = switch (options.rootMode()) {
                    case ROTATION_ONLY -> composed.withTranslation(tLocalBind.tx(), tLocalBind.ty(), tLocalBind.tz());
                    case ROTATION_AND_VERTICAL_OFFSET -> composed.withTranslation(
                            tLocalBind.tx(),
                            tLocalBind.ty() + (sourceModelPose.get(si).ty() - sourceBind.bindModel().get(si).ty()),
                            tLocalBind.tz());
                    case ROTATION_AND_VISUAL_OFFSET -> composed;
                };
            } else {
                tLocal = tLocalBind.multiply(sLocalDelta);
            }
            outModel[ti] = tp < 0 ? tLocal : outModel[tp].multiply(tLocal);
            outSkin[ti] = outModel[ti].multiply(targetBind.inverseBindModel().get(ti));
        }

        double rootDelta = distance(
                outModel[targetBind.motionRootIndex()],
                targetBind.bindModel().get(targetBind.motionRootIndex())
        );
        return new RetargetPose(List.of(outModel), List.of(outSkin), 0.0, 0.0, rootDelta, preservedAux);
    };

    /**
     * Selective port of legacy 4.0.0 {@code ReferenceRigFitter.applySourcePose()}
     * (Method B/D):
     * <ul>
     *   <li>Extracts proper polar rotation from model-space motion delta
     *       {@code sPose * sBind^-1} (rejects reflection/singularity).</li>
     *   <li>Preserves Bind Pose exactly when {@code sourcePose == sourceBind}
     *       and Identity when {@code sourceBind == targetBind}.</li>
     *   <li>Transfers unscaled root visual delta (never amplified by ratio) or
     *       keeps root translation locked when {@link RootTransferMode#ROTATION_ONLY}.</li>
     *   <li>Scales non-root authored local translation deltas proportionally by
     *       {@link RetargetOptions#localTransScaleX/Y/Z}.</li>
     *   <li>Holds unmatched auxiliary target joints rigid in their parent frame.</li>
     * </ul>
     */
    public static final PoseRetargeter REFERENCE_FIT = (sourceBind, sourceModelPose, targetBind, options) -> {
        validateInputs(sourceBind, sourceModelPose, targetBind, options);
        int n = targetBind.jointCount();
        AffineMat3x4[] outModel = new AffineMat3x4[n];
        AffineMat3x4[] outSkin = new AffineMat3x4[n];
        int[] order = targetBind.parentFirstOrder();

        double maxDistortion = 0.0;
        double maxScaleDev = 0.0;
        int preservedAux = 0;

        for (int ti : order) {
            String name = targetBind.jointNames().get(ti);
            int si = sourceBind.indexOf(name);
            int tp = targetBind.parentIndices()[ti];
            AffineMat3x4 bindJ = targetBind.bindModel().get(ti);

            if (si < 0) {
                AffineMat3x4 tLocalBind = targetBind.bindLocal().get(ti);
                outModel[ti] = tp < 0 ? tLocalBind : outModel[tp].multiply(tLocalBind);
                outSkin[ti] = outModel[ti].multiply(targetBind.inverseBindModel().get(ti));
                preservedAux++;
                continue;
            }

            AffineMat3x4 sMot = sourceModelPose.get(si).multiply(sourceBind.inverseBindModel().get(si));
            AffineMat3x4.PolarFactor factor = sMot.factorPolar();
            maxDistortion = Math.max(maxDistortion, factor.distortion());
            maxScaleDev = Math.max(maxScaleDev, Math.abs(factor.meanScale() - 1.0));

            // Q-03: apply bindAlign as a similarity transform on the motion delta
            // (R_align * R_src * R_align^-1 * bindJ) so Bind Pose (R_src = I) is
            // preserved exactly even for non-identity bindAlignRotations.
            AffineMat3x4 bindAlign = options.bindAlignRotations().getOrDefault(name, AffineMat3x4.IDENTITY);
            AffineMat3x4 alignRot = bindAlign.linearOnly().factorPolar().rotation();
            AffineMat3x4 motionRot = alignRot.multiply(factor.rotation()).multiply(alignRot.transposeLinear());
            AffineMat3x4 rot = motionRot.multiply(bindJ);

            double tx, ty, tz;
            if (ti == targetBind.motionRootIndex()) {
                tx = bindJ.tx();
                ty = bindJ.ty();
                tz = bindJ.tz();
                AffineMat3x4 srcBind = sourceBind.bindModel().get(si);
                AffineMat3x4 srcCur = sourceModelPose.get(si);
                if (options.rootMode() == RootTransferMode.ROTATION_AND_VERTICAL_OFFSET) {
                    // Epic Fight runtime contract: X/Z driven by entity movement, Y visual delta unscaled.
                    ty += srcCur.ty() - srcBind.ty();
                } else if (options.rootMode() == RootTransferMode.ROTATION_AND_VISUAL_OFFSET) {
                    // Unscaled visual delta: never amplified by target/source ratio.
                    tx += srcCur.tx() - srcBind.tx();
                    ty += srcCur.ty() - srcBind.ty();
                    tz += srcCur.tz() - srcBind.tz();
                }
            } else {
                int sp = sourceBind.parentIndices()[si];
                AffineMat3x4 sLocalCur = sp < 0
                        ? sourceModelPose.get(si)
                        : sourceModelPose.get(sp).inverse().multiply(sourceModelPose.get(si));
                AffineMat3x4 sLocalBind = sourceBind.bindLocal().get(si);
                double dx = (sLocalCur.tx() - sLocalBind.tx()) * options.localTransScaleX();
                double dy = (sLocalCur.ty() - sLocalBind.ty()) * options.localTransScaleY();
                double dz = (sLocalCur.tz() - sLocalBind.tz()) * options.localTransScaleZ();
                AffineMat3x4 tLocalBind = targetBind.bindLocal().get(ti);
                double[] worldT = outModel[tp].transformPoint(
                        tLocalBind.tx() + dx,
                        tLocalBind.ty() + dy,
                        tLocalBind.tz() + dz
                );
                tx = worldT[0];
                ty = worldT[1];
                tz = worldT[2];
            }

            outModel[ti] = rot.withTranslation(tx, ty, tz);
            outSkin[ti] = outModel[ti].multiply(targetBind.inverseBindModel().get(ti));
        }

        double rootDelta = distance(
                outModel[targetBind.motionRootIndex()],
                targetBind.bindModel().get(targetBind.motionRootIndex())
        );
        return new RetargetPose(
                List.of(outModel),
                List.of(outSkin),
                maxDistortion,
                maxScaleDev,
                rootDelta,
                preservedAux
        );
    };

    /**
     * Computes a safe proportional translation scale ratio from target vs source
     * root height (clamped to {@code [0.1, 10.0]}). Falls back to {@code 1.0}
     * if either root height is near zero.
     */
    public static double rootHeightRatio(BindRig sourceBind, BindRig targetBind) {
        double srcY = sourceBind.bindModel().get(sourceBind.motionRootIndex()).ty();
        double tgtY = targetBind.bindModel().get(targetBind.motionRootIndex()).ty();
        return safeRatio(tgtY, srcY);
    }

    /**
     * Q-05 comparison metric: ratio of torso column height ({@code Chest.y - Root.y})
     * between target and source rigs. Avoids bias when a floating boss sits high
     * off the ground (large {@code Root.y}) with a normal-sized torso.
     */
    public static double torsoHeightRatio(BindRig sourceBind, BindRig targetBind) {
        int sR = sourceBind.indexOf("Root"), sC = sourceBind.indexOf("Chest");
        int tR = targetBind.indexOf("Root"), tC = targetBind.indexOf("Chest");
        if (sR < 0 || sC < 0 || tR < 0 || tC < 0) return 1.0;
        double srcSpan = Math.abs(sourceBind.bindModel().get(sC).ty() - sourceBind.bindModel().get(sR).ty());
        double tgtSpan = Math.abs(targetBind.bindModel().get(tC).ty() - targetBind.bindModel().get(tR).ty());
        return safeRatio(tgtSpan, srcSpan);
    }

    /**
     * Q-05 comparison metric: ratio of shoulder-to-shoulder span between target
     * and source rigs.
     */
    public static double shoulderSpanRatio(BindRig sourceBind, BindRig targetBind) {
        int sL = sourceBind.indexOf("Arm_L"), sR = sourceBind.indexOf("Arm_R");
        int tL = targetBind.indexOf("Arm_L"), tR = targetBind.indexOf("Arm_R");
        if (sL < 0 || sR < 0 || tL < 0 || tR < 0) return 1.0;
        double srcSpan = distance(sourceBind.bindModel().get(sL), sourceBind.bindModel().get(sR));
        double tgtSpan = distance(targetBind.bindModel().get(tL), targetBind.bindModel().get(tR));
        return safeRatio(tgtSpan, srcSpan);
    }

    private static double safeRatio(double tgt, double src) {
        if (!Double.isFinite(src) || !Double.isFinite(tgt) || Math.abs(src) < 1.0E-4 || tgt <= 1.0E-4) {
            return 1.0;
        }
        return Math.max(0.1, Math.min(10.0, Math.abs(tgt / src)));
    }

    private static void validateInputs(
            BindRig sourceBind,
            List<AffineMat3x4> sourceModelPose,
            BindRig targetBind,
            RetargetOptions options) {
        Objects.requireNonNull(sourceBind, "sourceBind");
        Objects.requireNonNull(sourceModelPose, "sourceModelPose");
        Objects.requireNonNull(targetBind, "targetBind");
        Objects.requireNonNull(options, "options");
        if (sourceModelPose.size() != sourceBind.jointCount()) {
            throw new IllegalArgumentException(
                    "sourceModelPose length " + sourceModelPose.size()
                            + " != sourceBind joint count " + sourceBind.jointCount());
        }
    }

    private static double distance(AffineMat3x4 a, AffineMat3x4 b) {
        double dx = a.tx() - b.tx(), dy = a.ty() - b.ty(), dz = a.tz() - b.tz();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
