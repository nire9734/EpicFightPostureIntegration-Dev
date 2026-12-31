package dev.nire9734.epicfightposture.quality;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.AffineMat3x4;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.BindRig;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.PoseRetargeter;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetOptions;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetPose;

import java.util.List;
import java.util.Objects;

/**
 * Dev-tool-only legacy baseline (pre-CONNECT.2 Epic Fight local-delta transfer)
 * retained exclusively under {@code tools/quality/} for offline A/B/C/D
 * comparison. Never packaged into production mod JARs.
 */
public final class BaselineCurrentRetargeter {
    private BaselineCurrentRetargeter() {}

    public static final PoseRetargeter INSTANCE = (sourceBind, sourceModelPose, targetBind, options) -> {
        Objects.requireNonNull(sourceBind, "sourceBind");
        Objects.requireNonNull(sourceModelPose, "sourceModelPose");
        Objects.requireNonNull(targetBind, "targetBind");
        Objects.requireNonNull(options, "options");
        if (sourceModelPose.size() != sourceBind.jointCount()) {
            throw new IllegalArgumentException(
                    "sourceModelPose length " + sourceModelPose.size()
                            + " != sourceBind joint count " + sourceBind.jointCount());
        }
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

    private static double distance(AffineMat3x4 a, AffineMat3x4 b) {
        double dx = a.tx() - b.tx(), dy = a.ty() - b.ty(), dz = a.tz() - b.tz();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
