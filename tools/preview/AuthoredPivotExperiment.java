package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;

import java.util.*;

/** Isolates mapped pivot placement while retaining model-space bind axes, geometry and weights. */
final class AuthoredPivotExperiment {
    private AuthoredPivotExperiment() {}

    static Mesh moveOneToOnePivots(ModelSnapshot target, ReferenceRigFitter.FittedArtifact fit) {
        Rig original = target.rig();
        Rig fitted = fit.fittedRig();
        var uses = new HashMap<String, Integer>();
        for (String part : fit.sourceToTargetPart().values()) uses.merge(part, 1, Integer::sum);
        var model = new LinkedHashMap<String, AffineTransform>();
        var joints = new ArrayList<Rig.Joint>();
        for (String id : fitted.parentFirst()) {
            var joint = fitted.byId().get(id);
            var transform = fitted.modelBind().get(id);
            String part = fit.sourceToTargetPart().get(id);
            if (uses.getOrDefault(part, 0) == 1 && original.byId().containsKey(part) && joint.parentId().isPresent()) {
                transform = AffineTransform.fromColumns(transform.columnX(), transform.columnY(), transform.columnZ(),
                    original.modelBind().get(part).translation());
            }
            model.put(id, transform);
            var parent = joint.parentId().map(model::get).orElse(AffineTransform.IDENTITY);
            var local = parent.inverse().multiply(transform);
            joints.add(new Rig.Joint(id, joint.name(), joint.parentId(), joint.role(), local,
                Evidence.Observation.present(local.translation(), joint.evidence()), joint.evidence()));
        }
        var mesh = fit.fittedMesh();
        return new Mesh(new Rig(joints), mesh.vertices(), mesh.faces(), mesh.evidence());
    }

    static Pose transfer(Mesh trial, ReferenceRigFitter.FittedArtifact fit, Pose sourcePose) {
        return ReferenceRigFitter.applySourcePose(trial.rig(), sourcePose.rig(), sourcePose,
            fit.sourceMotionRoot(), CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET,
            fit.localTransScale(), fit.bindAlignRotations());
    }
}
