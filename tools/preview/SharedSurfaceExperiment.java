package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Fixed fit, fixed split geometry. Measure coincident seams or the closest bind pair between distinct owners. */
final class SharedSurfaceExperiment {
    enum Trial { ORIGINAL, PROXIMAL_PIVOT, DISTAL_PIVOT, BOTH_PIVOTS, RIGID, BLEND, PIVOT_BLEND }
    private record Pair(int a,int b) {}
    private final ReferenceRigFitter.FittedArtifact fit;
    private final Mesh mesh;
    private final String proximal,distal;
    private final boolean shared;
    private double bindGap;
    private final Set<Integer> first=new TreeSet<>(),second=new TreeSet<>(),seam=new TreeSet<>();
    private final List<Pair> edges=new ArrayList<>(),duplicates=new ArrayList<>();
    private final Map<Trial,Mesh> trials=new EnumMap<>(Trial.class);
    private final Map<Trial,Stats> results=new EnumMap<>(Trial.class);

    private static final class Stats {
        double maxGap, maxStretch, response;
        int frames;
    }

    private static String find(Rig rig,String name) {
        var ids=rig.joints().stream().filter(j->name.equals(j.name())).toList();
        if (ids.size()!=1) throw new IllegalArgumentException("ambiguous probe joint");
        return ids.get(0).id();
    }

    SharedSurfaceExperiment(ModelSnapshot target,Rig source,ReferenceRigFitter.FittedArtifact fit,String a,String b) {
        this.fit=fit;
        mesh=fit.fittedMesh();
        proximal=find(source,a);
        distal=find(source,b);
        String owner=Objects.requireNonNull(fit.sourceToTargetPart().get(proximal));
        String other=Objects.requireNonNull(fit.sourceToTargetPart().get(distal));
        shared=owner.equals(other);
        for (var face:mesh.faces()) {
            String id=face.ownerJoint().value().orElse("");
            if (!id.equals(proximal) && !id.equals(distal)) continue;
            var indices=face.indices();
            (id.equals(proximal)?first:second).addAll(indices);
            for (int i=0;i<indices.size();i++)
                edges.add(new Pair(indices.get(i),indices.get((i+1)%indices.size())));
        }
        if (!shared) {
            bindGap=Double.POSITIVE_INFINITY;
            for (int i:second) for (int j:first) {
                double distance=point(i).subtract(point(j)).length();
                if (distance<bindGap) {
                    bindGap=distance;
                    duplicates.clear();
                    duplicates.add(new Pair(i,j));
                }
            }
        } else for (int i:first) for (int j:second) if (point(i).subtract(point(j)).length()<1e-7) {
            duplicates.add(new Pair(i,j));
            seam.add(i);
            seam.add(j);
        }
        if (duplicates.isEmpty() || !Collections.disjoint(first,second)) throw new IllegalArgumentException("no split");
        for (int index:indices()) {
            var weights=mesh.vertices().get(index).skin().influences();
            if (weights.size()!=1 || weights.get(0).weight()!=1 ||
                !weights.get(0).jointId().equals(first.contains(index)?proximal:distal))
                throw new IllegalArgumentException("expected two rigid surface patches");
        }
        var pivot=target.rig().modelBind().get(owner).translation();
        var endPivot=target.rig().modelBind().get(other).translation();
        System.out.printf(Locale.ROOT,"SURFACE shared=%s bindGap=%.6f%n",shared,bindGap);
        System.out.printf(Locale.ROOT,"SURFACE first=%d second=%d seam=%d pairs=%d proximalOffset=%.6f distalOffset=%.6f%n",
            first.size(),second.size(),seam.size(),duplicates.size(),offset(proximal,pivot),offset(distal,endPivot));
        for (var trial:Trial.values()) {
            if (!shared && (trial==Trial.BLEND || trial==Trial.PIVOT_BLEND || trial==Trial.RIGID)) continue;
            if (shared && trial==Trial.BOTH_PIVOTS) continue;
            var rig=switch (trial) {
                case PROXIMAL_PIVOT -> move(mesh.rig(),proximal,pivot);
                case DISTAL_PIVOT,PIVOT_BLEND -> move(mesh.rig(),distal,endPivot);
                case BOTH_PIVOTS -> move(move(mesh.rig(),proximal,pivot),distal,endPivot);
                default -> mesh.rig();
            };
            // Evaluate only this two-joint surface through the same rigid/LBS matrices.
            trials.put(trial,rig==mesh.rig()?mesh:new Mesh(rig,mesh.vertices(),mesh.faces(),mesh.evidence()));
            var stats=new Stats();
            results.put(trial,stats);
            // RMS response of distal vertices to three unit-axis 30 degree probes.
            for (int i:second) {
                var lever=point(i).subtract(rig.modelBind().get(distal).translation());
                double scale=weight(trial,i)*2*Math.sin(Math.PI/12);
                stats.response+=scale*scale*2*lever.dot(lever)/(3*second.size());
            }
        }
    }

    private List<Integer> indices() {
        var ids=new ArrayList<>(first);
        ids.addAll(second);
        return ids;
    }
    private Vec3 point(int i) { return mesh.vertices().get(i).position(); }
    private double offset(String id,Vec3 pivot) {
        return mesh.rig().modelBind().get(id).translation().subtract(pivot).length();
    }
    private double weight(Trial trial,int index) {
        if (trial==Trial.RIGID) return 0;
        if ((trial==Trial.BLEND || trial==Trial.PIVOT_BLEND) && seam.contains(index)) return .5;
        return second.contains(index)?1:0;
    }

    // Keep every other model-space joint fixed, even children of the changed pivot.
    private Rig move(Rig rig,String selected,Vec3 pivot) {
        var bind=new HashMap<>(rig.modelBind());
        var old=bind.get(selected);
        bind.put(selected,AffineTransform.fromColumns(old.columnX(),old.columnY(),old.columnZ(),pivot));
        var joints=new ArrayList<Rig.Joint>();
        for (var joint:rig.joints()) {
            var parent=joint.parentId().map(bind::get).orElse(AffineTransform.IDENTITY);
            var local=parent.inverse().multiply(bind.get(joint.id()));
            joints.add(new Rig.Joint(joint.id(),joint.name(),joint.parentId(),joint.role(),local,
                Evidence.Observation.present(local.translation(),joint.evidence()),joint.evidence()));
        }
        return new Rig(joints);
    }

    ReferenceRigFitter.FittedArtifact distalTrial() {
        var trial=trials.get(Trial.DISTAL_PIVOT);
        return new ReferenceRigFitter.FittedArtifact(fit.result(),trial.rig(),trial,fit.sourceMotionRoot(),
            fit.localTransScale(),fit.sourceToTargetPart(),fit.bindAlignRotations());
    }

    void sample(Pose pose) {
        for (var trial:trials.keySet()) {
            var candidate=trials.get(trial);
            var current=AuthoredPivotExperiment.transfer(candidate,fit,pose);
            var inv=candidate.rig().inverseModelBind();
            var a=current.model().get(proximal).multiply(inv.get(proximal));
            var b=current.model().get(distal).multiply(inv.get(distal));
            var placed=new HashMap<Integer,Vec3>();
            for (int i:indices()) {
                double w=weight(trial,i);
                placed.put(i,a.transformPoint(point(i)).scale(1-w).add(b.transformPoint(point(i)).scale(w)));
            }
            var s=results.get(trial);
            s.frames++;
            for (var pair:duplicates)
                s.maxGap=Math.max(s.maxGap,placed.get(pair.a).subtract(placed.get(pair.b)).length()-bindGap);
            for (var pair:edges) {
                double length=point(pair.a).subtract(point(pair.b)).length();
                if (length>1e-7) s.maxStretch=Math.max(s.maxStretch,
                    Math.abs(placed.get(pair.a).subtract(placed.get(pair.b)).length()/length-1));
            }
        }
    }
    void report() {
        results.forEach((key,s)->System.out.printf(Locale.ROOT,
            "SURFACE %s frames=%d growth=%.6f edgeDeparture=%.6f response=%.6f%n",
            key,s.frames,s.maxGap,s.maxStretch,Math.sqrt(s.response)));
    }
}
