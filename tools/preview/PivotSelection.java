package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.ReferenceRigFitter.FittedArtifact;
import java.util.*;

/** One independent replacement per trial; never optimize joint identity against motion. */
final class PivotSelection {
    private record Link(int child,int parent,double gap) {}
    private record Score(double[] peaks,double worst,double path,double gain) {}
    private final Map<String,Set<Integer>> owners=new LinkedHashMap<>();
    private final List<Link> links=new ArrayList<>();
    private final FittedArtifact original;

    PivotSelection(FittedArtifact fit) {
        original=fit;
        var mesh=fit.fittedMesh();
        for (var face:mesh.faces()) owners.computeIfAbsent(face.ownerJoint().value().orElseThrow(),
            k->new LinkedHashSet<>()).addAll(face.indices());
        for (var entry:owners.entrySet()) {
            String parent=entry.getKey();
            do { parent=mesh.rig().byId().get(parent).parentId().orElse(null); }
            while (parent!=null && !owners.containsKey(parent));
            if (parent==null) continue;
            Link best=null;
            for (int i:entry.getValue()) for (int j:owners.get(parent)) {
                double gap=mesh.vertices().get(i).position().subtract(mesh.vertices().get(j).position()).length();
                if (best==null || gap<best.gap) best=new Link(i,j,gap);
            }
            links.add(Objects.requireNonNull(best));
        }
    }

    private Score evaluate(FittedArtifact fit,List<Pose> poses) {
        var path=new TransferAudit(poses.get(0).rig(),fit);
        var peaks=new double[links.size()];
        double worst=0;
        for (var source:poses) {
            var current=MotionQualityReport.transfer(fit,source);
            path.sample(source,current);
            var verts=CpuSkinner.deform(fit.fittedMesh(),current).vertices();
            int k=0;
            for (var link:links) {
                double growth=verts.get(link.child).position().subtract(verts.get(link.parent).position()).length()-link.gap;
                peaks[k]=Math.max(peaks[k],growth);
                worst=Math.max(worst,growth);
                k++;
            }
        }
        return new Score(peaks,worst,path.rms(),path.gain());
    }

    static FittedArtifact withMesh(FittedArtifact fit,Mesh mesh) {
        return new FittedArtifact(fit.result(),mesh.rig(),mesh,fit.sourceMotionRoot(),fit.localTransScale(),
            fit.sourceToTargetPart(),fit.bindAlignRotations());
    }

    private double response(String id,Vec3 pivot) {
        double sum=0;
        for (int i:owners.get(id)) {
            var r=original.fittedMesh().vertices().get(i).position().subtract(pivot);
            sum+=r.dot(r);
        }
        return Math.sqrt(sum/owners.get(id).size());
    }

    FittedArtifact choose(String key,ModelSnapshot target,List<Pose> train) {
        var base=evaluate(original,train);
        var best=base;
        var result=original;
        String selected="unchanged";
        var bindings=original.sourceToTargetPart();
        var rig=original.fittedRig();
        int count=0;
        for (String id:rig.parentFirst()) {
            String part=bindings.get(id);
            if (part==null || !owners.containsKey(id) || Collections.frequency(bindings.values(),part)!=1
                || !target.rig().byId().containsKey(part) || id.equals(original.sourceMotionRoot())) continue;
            var start=rig.modelBind().get(id).translation();
            var diff=target.rig().modelBind().get(part).translation().subtract(start);
            if (diff.length()<1e-6) continue;
            for (double t:new double[]{.5,1}) {
                count++;
                var pivot=start.add(diff.scale(t));
                var next=SharedSurfaceExperiment.move(rig,id,pivot);
                var mesh=original.fittedMesh();
                var fit=withMesh(original,new Mesh(next,mesh.vertices(),mesh.faces(),mesh.evidence()));
                var score=evaluate(fit,train);
                double ratio=response(id,pivot)/response(id,start);
                boolean safe=ratio>=.75 && ratio<=1.33 && score.path<=base.path*1.05 &&
                    Math.abs(score.gain-1)<=Math.abs(base.gain-1)+.05;
                for (int i=0;i<links.size();i++) if (score.peaks[i]>base.peaks[i]+.01) safe=false;
                System.out.printf(Locale.ROOT,"CANDIDATE %s %s %.1f gap=%.6f path=%.6f gain=%.6f lever=%.6f safe=%b%n",
                    key,id,t,score.worst,score.path,score.gain,ratio,safe);
                if (safe && score.worst+1e-6<best.worst) {
                    selected=id+"@"+t;
                    best=score;
                    result=fit;
                }
            }
        }
        System.out.printf(Locale.ROOT,"SELECT %s candidates=%d frames=%d %s gap=%.6f->%.6f%n",
            key,count,train.size(),selected,base.worst,best.worst);
        return result;
    }
}
