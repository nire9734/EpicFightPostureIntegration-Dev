package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Compare root-relative paths in units of each rig's bind radius, and local basis changes. */
final class TransferAudit {
    private record Frame(Rig rig, String root, double radius) {
        static Frame of(Rig rig, String root, Set<String> ids) {
            var origin = rig.modelBind().get(root).translation();
            double radius = ids.stream().mapToDouble(id ->
                rig.modelBind().get(id).translation().subtract(origin).length()).max().orElse(0);
            return new Frame(rig,root,radius);
        }
        Vec3 displacement(Pose pose, String id) {
            var current = pose.model().get(id).translation().subtract(pose.model().get(root).translation());
            var rest = rig.modelBind().get(id).translation().subtract(rig.modelBind().get(root).translation());
            return current.subtract(rest).scale(1/radius);
        }
        AffineTransform delta(Pose pose, String id) {
            return pose.local().get(id).multiply(rig.byId().get(id).localBind().inverse());
        }
    }

    private final Set<String> ids;
    private final Frame a, b;
    private long count;
    private double error, input, output, basis;
    TransferAudit(Rig source, ReferenceRigFitter.FittedArtifact fit) {
        ids = new TreeSet<>(fit.sourceToTargetPart().keySet());
        ids.retainAll(source.byId().keySet());
        ids.remove(fit.sourceMotionRoot());
        a = Frame.of(source,fit.sourceMotionRoot(),ids);
        b = Frame.of(fit.fittedRig(),fit.sourceMotionRoot(),ids);
    }
    void sample(Pose source, Pose fitted) {
        if (Math.min(a.radius,b.radius) < 1e-8) return;
        for (String id : ids) {
            var x = a.displacement(source,id);
            var y = b.displacement(fitted,id);
            var d = x.subtract(y);
            error += d.dot(d);
            input += x.dot(x);
            output += y.dot(y);
            var l = a.delta(source,id);
            var r = b.delta(fitted,id);
            basis += chord(l.columnX(),r.columnX()) + chord(l.columnY(),r.columnY()) + chord(l.columnZ(),r.columnZ());
            count++;
        }
    }
    private static double chord(Vec3 x, Vec3 y) {
        var d = x.normalized().subtract(y.normalized());
        return d.dot(d);
    }
    double rms() { return Math.sqrt(error/count); }
    double gain() { return input>0 ? Math.sqrt(output/input) : Double.NaN; }

    void print(String key) {
        System.out.printf(Locale.ROOT,"PATH %s n=%d rms=%.5f gain=%.5f basis=%.5f%n",key,count,
            Math.sqrt(error/count),input > 0 ? Math.sqrt(output/input) : Double.NaN,Math.sqrt(basis/(3*count)));
    }
}
