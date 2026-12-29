package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/**
 * Provider-specific expander for vanilla EnderDragon's procedural rendering.
 *
 * <p>Vanilla {@code EnderDragonRenderer} draws a single {@code neck} ModelPart
 * 5 times along the neck chain and 12 times along the tail chain at render time,
 * so a static {@code ModelLayer} bake contains only 21 parts. This provider
 * expands that real template geometry and its UVs into the rendered 5-segment
 * neck + 12-segment tail chains and parents legs/wings under {@code body}.</p>
 *
 * <p>Uses ZERO Epic Fight armature or mesh data. Never grants runtime admission.</p>
 */
public final class EnderDragonProceduralSnapshotProvider {
    public static final int NECK_SEGMENTS = 5;
    public static final int TAIL_SEGMENTS = 12;

    private EnderDragonProceduralSnapshotProvider() {}

    public static ModelSnapshot expand(ModelSnapshot raw) {
        Objects.requireNonNull(raw, "raw");
        var rm = raw.mesh().value().orElseThrow(() -> new IllegalArgumentException("missing raw dragon mesh"));
        var rr = raw.rig();
        var ev = new Evidence(Evidence.Origin.VIRTUAL, "efpi:ender-dragon-procedural-provider",
            "vanilla EnderDragonModel instanced neck(x5)+tail(x12) expansion; exact template geometry/UVs preserved");

        String bodyId = findPart(rr, ":body");
        String neckId = findPart(rr, ":neck");
        String headId = findPart(rr, ":head");
        String jawId  = findPart(rr, ":jaw");

        var neckFaces = rm.faces().stream()
            .filter(f -> f.ownerJoint().value().filter(neckId::equals).isPresent()).toList();
        if (neckFaces.isEmpty()) throw new IllegalArgumentException("dragon template neck part has no faces");

        double bz0 = Double.POSITIVE_INFINITY, bz1 = Double.NEGATIVE_INFINITY;
        double by0 = Double.POSITIVE_INFINITY, by1 = Double.NEGATIVE_INFINITY;
        for (var f : rm.faces()) {
            if (f.ownerJoint().value().filter(bodyId::equals).isPresent()) {
                for (int vi : f.indices()) {
                    var p = rm.vertices().get(vi).position();
                    bz0 = Math.min(bz0, p.z()); bz1 = Math.max(bz1, p.z());
                    by0 = Math.min(by0, p.y()); by1 = Math.max(by1, p.y());
                }
            }
        }
        double bodyCenterY = 0.5 * (by0 + by1);

        double nz0 = Double.POSITIVE_INFINITY, nz1 = Double.NEGATIVE_INFINITY;
        double ny0 = Double.POSITIVE_INFINITY, ny1 = Double.NEGATIVE_INFINITY;
        for (var f : neckFaces) {
            for (int vi : f.indices()) {
                var p = rm.vertices().get(vi).position();
                nz0 = Math.min(nz0, p.z()); nz1 = Math.max(nz1, p.z());
                ny0 = Math.min(ny0, p.y()); ny1 = Math.max(ny1, p.y());
            }
        }
        double step = nz1 - nz0;
        if (step <= 1e-6) throw new IllegalArgumentException("dragon template neck has zero depth");
        var neckCenterInv = AffineTransform.translation(new Vec3(0.0, -0.5 * (ny0 + ny1), -0.5 * (nz0 + nz1)));

        var skip = Set.of(neckId, headId, jawId);
        var newJoints = new ArrayList<Rig.Joint>();
        var newGlobals = new LinkedHashMap<String, AffineTransform>();
        for (String jid : rr.parentFirst()) {
            if (skip.contains(jid)) continue;
            var j = rr.byId().get(jid);
            var g = rr.modelBind().get(jid);
            newGlobals.put(jid, g);
            var parOpt = j.parentId();
            var loc = j.localBind();
            if (parOpt.isPresent() && !jid.equals(bodyId)
                && rr.byId().get(parOpt.get()).parentId().isEmpty()
                && (jid.contains("leg") || jid.contains("wing"))) {
                parOpt = Optional.of(bodyId);
                loc = rr.modelBind().get(bodyId).inverse().multiply(g);
            }
            newJoints.add(new Rig.Joint(jid, j.name(), parOpt, j.role(), loc,
                Evidence.Observation.present(loc.translation(), ev), ev));
        }

        var bodyG = newGlobals.get(bodyId);
        var prevG = bodyG;
        for (int i = 0; i < NECK_SEGMENTS; i++) {
            String sid = "proc:neck_" + i;
            String par = (i == 0) ? bodyId : ("proc:neck_" + (i - 1));
            var g = AffineTransform.translation(new Vec3(0.0, bodyCenterY, bz0 - (i + 0.5) * step));
            var loc = prevG.inverse().multiply(g);
            newGlobals.put(sid, g);
            newJoints.add(new Rig.Joint(sid, "neck_" + i, Optional.of(par), Rig.Role.JOINT, loc,
                Evidence.Observation.present(loc.translation(), ev), ev));
            prevG = g;
        }
        var headOldP = rr.modelBind().get(headId).translation();
        var headNewG = AffineTransform.translation(new Vec3(0.0, bodyCenterY, bz0 - NECK_SEGMENTS * step - 0.375));
        var headShift = headNewG.translation().subtract(headOldP);
        var headLoc = prevG.inverse().multiply(headNewG);
        newGlobals.put(headId, headNewG);
        newJoints.add(new Rig.Joint(headId, rr.byId().get(headId).name(), Optional.of("proc:neck_" + (NECK_SEGMENTS - 1)),
            Rig.Role.JOINT, headLoc, Evidence.Observation.present(headLoc.translation(), ev), ev));

        var jawNewG = AffineTransform.translation(rr.modelBind().get(jawId).translation().add(headShift));
        var jawLoc = headNewG.inverse().multiply(jawNewG);
        newGlobals.put(jawId, jawNewG);
        newJoints.add(new Rig.Joint(jawId, rr.byId().get(jawId).name(), Optional.of(headId),
            Rig.Role.JOINT, jawLoc, Evidence.Observation.present(jawLoc.translation(), ev), ev));

        prevG = bodyG;
        for (int i = 0; i < TAIL_SEGMENTS; i++) {
            String sid = "proc:tail_" + i;
            String par = (i == 0) ? bodyId : ("proc:tail_" + (i - 1));
            var g = AffineTransform.translation(new Vec3(0.0, bodyCenterY, bz1 + (i + 0.5) * step));
            var loc = prevG.inverse().multiply(g);
            newGlobals.put(sid, g);
            newJoints.add(new Rig.Joint(sid, "tail_" + i, Optional.of(par), Rig.Role.JOINT, loc,
                Evidence.Observation.present(loc.translation(), ev), ev));
            prevG = g;
        }

        var rig = new Rig(newJoints);
        var vs = new ArrayList<Mesh.Vertex>();
        var fs = new ArrayList<Mesh.Face>();
        for (var f : rm.faces()) {
            var ow = f.ownerJoint().value().orElse("");
            if (ow.equals(neckId)) continue;
            var shift = (ow.equals(headId) || ow.equals(jawId)) ? headShift : Vec3.ZERO;
            var skin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(ow, 1.0)), ev);
            var ix = new ArrayList<Integer>(f.indices().size());
            for (int vi : f.indices()) {
                var v = rm.vertices().get(vi);
                ix.add(vs.size());
                vs.add(new Mesh.Vertex(v.position().add(shift), v.normal(), v.uvSets(), v.color(), skin, ev));
            }
            fs.add(new Mesh.Face(ix, f.ownerJoint(), f.material(), f.textureLayer(), ev));
        }

        var instanceIds = new ArrayList<String>(NECK_SEGMENTS + TAIL_SEGMENTS);
        for (int i = 0; i < NECK_SEGMENTS; i++) instanceIds.add("proc:neck_" + i);
        for (int i = 0; i < TAIL_SEGMENTS; i++) instanceIds.add("proc:tail_" + i);
        for (String sid : instanceIds) {
            var xform = rig.modelBind().get(sid).multiply(neckCenterInv);
            var skin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(sid, 1.0)), ev);
            for (var f : neckFaces) {
                var ix = new ArrayList<Integer>(f.indices().size());
                for (int vi : f.indices()) {
                    var v = rm.vertices().get(vi);
                    ix.add(vs.size());
                    vs.add(new Mesh.Vertex(xform.transformPoint(v.position()), v.normal(), v.uvSets(), v.color(), skin, ev));
                }
                fs.add(new Mesh.Face(ix, Evidence.Observation.present(sid, ev), f.material(), f.textureLayer(), ev));
            }
        }
        return new ModelSnapshot("vanilla-procedural", "diagnostic:ender_dragon_expanded",
            raw.variant(), raw.generation(), raw.sourceFrame(), rig,
            Evidence.Observation.present(new Mesh(rig, vs, fs, ev), ev), ev);
    }

    private static String findPart(Rig rig, String suffix) {
        return rig.parentFirst().stream().filter(id -> id.endsWith(suffix)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("missing dragon part ending with " + suffix));
    }
}
