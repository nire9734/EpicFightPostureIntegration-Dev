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

    // Counterfactual: collapse weights of shared regions onto their first parent-first joint.
    // Keep all vertices, faces, pivots and animation tracks intact.
    static Mesh rigidShared(ReferenceRigFitter.FittedArtifact fit) {
        var mesh = fit.fittedMesh();
        var first = new HashMap<String,String>();
        var replace = new HashMap<String,String>();
        for (String id : mesh.rig().parentFirst()) {
            String part = fit.sourceToTargetPart().get(id);
            if (part == null) continue;
            String previous = first.putIfAbsent(part,id);
            if (previous != null) replace.put(id,previous);
        }
        int changed = 0;
        var vertices = new ArrayList<Mesh.Vertex>();
        for (var v : mesh.vertices()) {
            var weights = new LinkedHashMap<String,Double>();
            boolean touched = false;
            for (var w : v.skin().influences()) {
                touched |= replace.containsKey(w.jointId());
                weights.merge(replace.getOrDefault(w.jointId(),w.jointId()),w.weight(),Double::sum);
            }
            if (!touched) { vertices.add(v); continue; }
            changed++;
            var skin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED,weights.entrySet().stream()
                .map(e -> new Mesh.Influence(e.getKey(),e.getValue())).toList(),v.skin().evidence());
            vertices.add(new Mesh.Vertex(v.position(),v.normal(),v.uvSets(),v.color(),skin,v.evidence()));
        }
        System.out.println("SHARED remapped joints="+replace+" vertices="+changed);
        return new Mesh(mesh.rig(),vertices,mesh.faces(),mesh.evidence());
    }

    // Reinterpret each bind-relative joint rotation in the authored basis.
    // Keep the fitted local translations, including any clip translation, unchanged.
    static Pose authoredAxes(Pose pose, Rig target, Map<String,String> bindings) {
        var local = new LinkedHashMap<>(pose.local());
        for (var e : bindings.entrySet()) {
            String id = e.getKey();
            if (!target.byId().containsKey(e.getValue())) continue;
            var original = target.modelBind().get(e.getValue());
            var fitted = pose.rig().modelBind().get(id);
            var change = fitted.inverse().multiply(original);
            var bind = pose.rig().byId().get(id).localBind();
            var current = local.get(id);
            var delta = bind.inverse().multiply(current);
            var next = bind.multiply(change).multiply(delta).multiply(change.inverse());
            local.put(id,AffineTransform.fromColumns(next.columnX(),next.columnY(),next.columnZ(),current.translation()));
        }
        return new Pose(pose.rig(),local);
    }

    static Pose transfer(Mesh trial, ReferenceRigFitter.FittedArtifact fit, Pose sourcePose) {
        return ReferenceRigFitter.applySourcePose(trial.rig(), sourcePose.rig(), sourcePose,
            fit.sourceMotionRoot(), CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET,
            fit.localTransScale(), fit.bindAlignRotations());
    }
}
