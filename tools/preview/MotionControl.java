package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.nio.file.*;
import java.util.*;

/** Positive control only: recover shuffled joint identities across two actions on the same rig. */
public final class MotionControl {
    private record Feature(int index, double radius, String token, double activity) {}

    private static List<Feature> describe(LocalReplay.Input in) {
        var rig = in.source().rig();
        var ids = rig.parentFirst();
        var origin = rig.modelBind().get(ids.get(0)).translation();
        var result = new ArrayList<Feature>();
        for (String id : ids) {
            var joint = rig.byId().get(id);
            double sum = 0;
            var inv = joint.localBind().inverse();
            for (var sample : in.samples()) {
                var delta = sample.pose().local().get(id).multiply(inv);
                sum += delta.columnX().normalized().subtract(new Vec3(1,0,0)).length()
                     + delta.columnY().normalized().subtract(new Vec3(0,1,0)).length()
                     + delta.columnZ().normalized().subtract(new Vec3(0,0,1)).length();
            }
            double radius = rig.modelBind().get(id).translation().subtract(origin).length();
            result.add(new Feature(result.size(),radius,joint.name().split("_")[0],sum/in.samples().size()));
        }
        return result;
    }

    private static double cost(Feature a, Feature b, int mode) {
        double c = Math.abs(a.radius-b.radius);
        if ((mode & 1) != 0 && a.token.equals(b.token)) c -= .2;
        if ((mode & 2) != 0 && Math.min(a.activity,b.activity) > 1e-5)
            c -= .1 * Math.min(a.activity,b.activity)/Math.max(a.activity,b.activity);
        return c;
    }

    public static void main(String[] args) throws Exception {
        if (!Arrays.equals(StructureExperiment.assign(new double[][]{{0,.1,.48},{.01,1,.48}}),new int[]{1,0}))
            throw new AssertionError("augmenting path");
        if (!Arrays.equals(StructureExperiment.assign(new double[][]{{.7,.48}}),new int[]{1}))
            throw new AssertionError("outside option");
        var clips = new ArrayList<List<Feature>>();
        var negatives = new ArrayList<ModelSnapshot>();
        ModelSnapshot reference = null;
        try (var paths = Files.list(Path.of(args[0]))) {
            for (var path : paths.filter(p -> p.toString().endsWith(".efpireplay")).sorted().toList()) {
                var in = LocalReplay.read(path);
                String id = in.target().modelId();
                if (id.contains("illusioner") || id.contains("silverfish")) negatives.add(in.target());
                if (in.target().modelId().equals("diagnostic:basic") && !in.label().contains("spider")
                        && !in.samples().isEmpty()) {
                    if (reference == null) reference = in.source();
                    if (!reference.rig().parentFirst().equals(in.source().rig().parentFirst()))
                        throw new IllegalArgumentException("inconsistent ground truth order");
                    clips.add(describe(in));
                }
            }
        }
        for (var target : negatives) {
            var result = BodyRegionMatcher.match(Objects.requireNonNull(reference),target);
            if (!result.state().equals("VARIANT_CONFLICT_PENDING")) throw new AssertionError(result.state());
            StructureExperiment.matrix(target.modelId(),reference,target,result);
        }
        System.out.println("held negatives="+negatives.size());
        if (args.length > 1) {
            try (var files = Files.list(Path.of(args[1]))) {
                for (var path : files.filter(p -> p.toString().endsWith("_posed.efpireplay")).toList()) {
                    var current = LocalReplay.read(path).target().rig();
                    var initial = LocalReplay.read(path.resolveSibling(path.getFileName().toString()
                        .replace("_posed.", "."))).target().rig();
                    int common = 0, changed = 0;
                    for (var id : current.parentFirst()) if (initial.byId().containsKey(id)) {
                        common++;
                        var a = current.byId().get(id).localBind();
                        var b = initial.byId().get(id).localBind();
                        if (a.columnX().subtract(b.columnX()).length() + a.columnY().subtract(b.columnY()).length()
                            + a.columnZ().subtract(b.columnZ()).length() > 1e-5) changed++;
                    }
                    System.out.println(path.getFileName()+" changed local bases="+changed+"/"+common);
                }
            }
        }
        if (clips.size() < 2) throw new IllegalArgumentException("need two clips");
        int[] hits = new int[4];
        int total = 0;
        for (int x = 0; x < clips.size(); x++) for (int y = 0; y < clips.size(); y++) {
            if (x == y) continue;
            var a = clips.get(x);
            var b = new ArrayList<>(clips.get(y));
            if (a.size() != b.size()) throw new IllegalArgumentException("different rigs");
            Collections.shuffle(b,new Random(31L*x+y));
            int n = a.size();
            total += n;
            for (int mode = 0; mode < 4; mode++) {
                double[][] costs = new double[n][n];
                for (int i = 0; i < n; i++) for (int j = 0; j < n; j++)
                    costs[i][j] = cost(a.get(i),b.get(j),mode);
                int[] match = StructureExperiment.assign(costs);
                for (int i = 0; i < n; i++) if (b.get(match[i]).index == i) hits[mode]++;
            }
        }
        System.out.println("clips="+clips.size()+" total="+total+" radial/+name/+motion/+both="+Arrays.toString(hits));
    }
}
