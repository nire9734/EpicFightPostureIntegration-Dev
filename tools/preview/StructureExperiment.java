package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.BodyRegionMatcher.*;
import java.util.*;

/** Offline only. Neither the optimizer nor its scores authorize a fit. */
final class StructureExperiment {
    enum Mode { SHAPE, NAME, TREE, FUSION }
    private static final double UNKNOWN = .48;

    // Rectangular shortest augmenting paths. Each row has its own outside option.
    static int[] assign(double[][] cost) {
        int n = cost.length, m = cost[0].length;
        if (n > m) throw new IllegalArgumentException();
        double[] u = new double[n+1], v = new double[m+1];
        int[] p = new int[m+1], prev = new int[m+1];
        for (int row = 1; row <= n; row++) {
            p[0] = row;
            boolean[] used = new boolean[m+1];
            double[] slack = new double[m+1];
            Arrays.fill(slack, Double.POSITIVE_INFINITY);
            int j = 0;
            do {
                used[j] = true;
                int i = p[j], next = 0;
                double step = Double.POSITIVE_INFINITY;
                for (int k = 1; k <= m; k++) if (!used[k]) {
                    double d = cost[i-1][k-1] - u[i] - v[k];
                    if (!Double.isFinite(d)) throw new IllegalArgumentException();
                    if (d < slack[k]) { slack[k] = d; prev[k] = j; }
                    if (slack[k] < step) { step = slack[k]; next = k; }
                }
                for (int k = 0; k <= m; k++) {
                    if (used[k]) { u[p[k]] += step; v[k] -= step; }
                    else slack[k] -= step;
                }
                j = next;
            } while (p[j] != 0);
            do {
                int k = prev[j];
                p[j] = p[k];
                j = k;
            } while (j != 0);
        }
        int[] result = new int[n];
        for (int k = 1; k <= m; k++) if (p[k] != 0) result[p[k]-1] = k-1;
        return result;
    }

    private static Set<String> words(String name) {
        var result = new HashSet<String>();
        String leaf = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf(':')) + 1);
        for (String w : leaf.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (w.equals("l")) w = "left";
            if (w.equals("r")) w = "right";
            if (w.length() > 1) result.add(w);
        }
        return result;
    }

    private static double lexical(Set<String> a, Set<String> b) {
        for (String side : List.of("left", "right")) {
            if (a.contains(side) && b.contains(side.equals("left") ? "right" : "left")) return .6;
        }
        for (String w : a) if (!w.equals("left") && !w.equals("right") && b.contains(w))
            return -.46 / Math.max(1, b.size() - a.size() + 1);
        return 0;
    }

    private static boolean ancestor(Rig rig, String a, String b) {
        for (String id = b; id != null; id = rig.byId().get(id).parentId().orElse(null))
            if (a.equals(id)) return true;
        return false;
    }

    // Compare the partial orders, permitting intermediate joints and flattened branches.
    private static int relation(Rig rig, String a, String b) {
        return ancestor(rig,a,b) ? 1 : ancestor(rig,b,a) ? -1 : 0;
    }

    static List<MatchPair> solve(Rig source, Rig target, List<SourceRegion> regions,
                                 List<TargetPart> parts, Map<String,String> aliases, Mode mode) {
        return solve(source,target,regions,parts,aliases,mode,(src,id) -> 0);
    }

    static List<MatchPair> solve(Rig source, Rig target, List<SourceRegion> regions,
                                 List<TargetPart> parts, Map<String,String> aliases, Mode mode,
                                 java.util.function.ToDoubleBiFunction<String,String> adjustment) {
        return solve(source,target,regions,parts,aliases,mode,adjustment,false,false);
    }

    static List<MatchPair> solve(Rig source, Rig target, List<SourceRegion> regions,
                                 List<TargetPart> parts, Map<String,String> aliases, Mode mode,
                                 java.util.function.ToDoubleBiFunction<String,String> adjustment, boolean ordered, boolean promote) {
        if (regions.isEmpty()) return List.of();
        boolean names = mode == Mode.NAME || mode == Mode.FUSION;
        var nodes = new ArrayList<TargetPart>();
        var proxy = new ArrayList<TargetPart>();
        var tokens = new ArrayList<Set<String>>();
        for (var part : parts) {
            // An empty pivot can control geometry. Use its largest descendant as a noisy observation.
            String id = part.jointId();
            var observed = part.faces() > 0 ? part : parts.stream()
                .filter(t -> t.faces() > 0 && ancestor(target, id, t.jointId()))
                .max(Comparator.comparingDouble(t -> t.normSize().length())).orElse(null);
            if (observed == null) continue;
            nodes.add(part);
            proxy.add(observed);
            if (names) tokens.add(words(aliases.getOrDefault(id, target.byId().get(id).name())));
        }
        int n = regions.size(), m = nodes.size();
        double[][] base = new double[n][m+n];
        for (int i = 0; i < n; i++) {
            Arrays.fill(base[i], UNKNOWN);
            var s = regions.get(i);
            var label = names ? words(source.byId().get(s.rootJoint()).name()) : Set.<String>of();
            for (int j = 0; j < m; j++) {
                var t = proxy.get(j);
                double d = s.normCenter().subtract(t.normCenter()).length();
                double size = s.normSize().subtract(t.normSize()).length();
                base[i][j] = d + .5*size + (nodes.get(j).faces() == 0 ? .08 : 0)
                    + (names ? lexical(label,tokens.get(j)) : 0) + adjustment.applyAsDouble(s.rootJoint(),nodes.get(j).jointId());
            }
        }
        if (ordered) return new OrderedExperiment(source,target,promote).solve(regions,nodes,proxy,base,UNKNOWN);
        int[] match = assign(base);
        double[][] score = base;
        if (mode == Mode.TREE || mode == Mode.FUSION) {
            // Two bounded linearizations of a pairwise objective, no claim of global optimality.
            for (int round = 0; round < 2; round++) {
                score = new double[n][];
                for (int i = 0; i < n; i++) {
                    score[i] = base[i].clone();
                    for (int k = 0; k < n; k++) if (i != k && match[k] < m) {
                        int r = relation(source, regions.get(i).rootJoint(), regions.get(k).rootJoint());
                        for (int j = 0; j < m; j++) if (j != match[k]) {
                            int other = relation(target,nodes.get(j).jointId(),nodes.get(match[k]).jointId());
                            score[i][j] += r != other ? .085 : r == 0 ? 0 : -.045;
                        }
                    }
                }
                match = assign(score);
            }
        }
        var pairs = new ArrayList<MatchPair>();
        for (int i = 0; i < n; i++) if (match[i] < m) {
            int j = match[i];
            var s = regions.get(i);
            var t = proxy.get(j);
            pairs.add(new MatchPair(s.rootJoint(),s.distalJoint(),nodes.get(j).jointId(),score[i][j],
                s.normCenter().subtract(t.normCenter()).length(),s.normSize().subtract(t.normSize()).length(),
                s.normCenter().x()*t.normCenter().x() >= 0));
        }
        return pairs;
    }

    static int lexicalSupport(List<MatchPair> pairs,Rig source,Rig target,Map<String,String> aliases) {
        int total=0;
        for (var pair:pairs) {
            var id=pair.targetJoint();
            double cost=lexical(words(source.byId().get(pair.sourceRoot()).name()),
                words(aliases.getOrDefault(id,target.byId().get(id).name())));
            total+=cost<0?1:cost>0?-1:0;
        }
        return total;
    }

    static void log(String key, String method, List<MatchPair> pairs, Rig source, Rig target,
                    Map<String,String> aliases, long nanos) {
        var labels = new StringJoiner(",");
        for (var p : pairs) labels.add(source.byId().get(p.sourceRoot()).name() + "=" +
            aliases.getOrDefault(p.targetJoint(),target.byId().get(p.targetJoint()).name()));
        System.out.println("TRIAL\t"+key+"\t"+method+"\t"+nanos+"\t"+labels);
    }

    static void matrix(String key, ModelSnapshot source, ModelSnapshot target, Result current) {
        var regions = BodyRegionMatcher.extractSourceRegions(source);
        var parts = BodyRegionMatcher.analyzeAggregated(target).parts();
        log(key,current.state(),current.matches(),source.rig(),target.rig(),Map.of(),0);
        long start = System.nanoTime();
        var graph = RegionGraphExperiment.search(source.rig(),target.rig(),regions,parts).get(0);
        log(key,"graph",graph.matches(),source.rig(),target.rig(),Map.of(),System.nanoTime()-start);
        for (var mode : Mode.values()) {
            start = System.nanoTime();
            var pairs = solve(source.rig(),target.rig(),regions,parts,Map.of(),mode);
            log(key,mode.name(),pairs,source.rig(),target.rig(),Map.of(),System.nanoTime()-start);
        }
    }
}
