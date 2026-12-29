package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;

import java.util.*;

/** Bounded beam search over complete, one-to-one diagnostic region assignments. */
final class RegionGraphExperiment {
    private static final int BEAM_SIZE = 48;
    private static final int CANDIDATES_PER_REGION = 20;
    private static final double OMIT_COST = 0.62;

    private RegionGraphExperiment() {}

    record Hypothesis(List<BodyRegionMatcher.MatchPair> matches, double cost) {}

    private record Graph(Map<String, Map<String, Integer>> ancestorDistances, Map<String, Integer> branches) {
        static Graph of(Rig rig, Set<String> regions) {
            var distances = new LinkedHashMap<String, Map<String, Integer>>();
            var branches = new LinkedHashMap<String, Integer>();
            for (String id : regions) {
                var ancestors = new LinkedHashMap<String, Integer>();
                int distance = 1;
                for (String parent = rig.byId().get(id).parentId().orElse(null); parent != null;
                     parent = rig.byId().get(parent).parentId().orElse(null)) {
                    if (regions.contains(parent)) ancestors.put(parent, distance++);
                }
                distances.put(id, ancestors);
                int count = 0;
                for (String child : rig.children().get(id)) {
                    if (hasRegion(rig, child, regions)) count++;
                }
                branches.put(id, count);
            }
            return new Graph(distances, branches);
        }

        private static boolean hasRegion(Rig rig, String root, Set<String> regions) {
            if (regions.contains(root)) return true;
            for (String child : rig.children().get(root)) {
                if (hasRegion(rig, child, regions)) return true;
            }
            return false;
        }

        int distance(String ancestor, String descendant) {
            return ancestorDistances.get(descendant).getOrDefault(ancestor, 0);
        }
    }

    static List<Hypothesis> search(Rig source, Rig target, List<BodyRegionMatcher.SourceRegion> sourceRegions,
                                   List<BodyRegionMatcher.TargetPart> targetParts) {
        var available = targetParts.stream().filter(part -> part.faces() > 0).toList();
        var byId = new LinkedHashMap<String, BodyRegionMatcher.SourceRegion>();
        for (var region : sourceRegions) byId.put(region.rootJoint(), region);
        var targetIds = new LinkedHashSet<String>();
        for (var part : available) targetIds.add(part.jointId());
        var sourceGraph = Graph.of(source, byId.keySet());
        var targetGraph = Graph.of(target, targetIds);
        var beam = List.of(new Hypothesis(List.of(), 0));
        for (String id : source.parentFirst()) {
            var region = byId.get(id);
            if (region == null) continue;
            var candidates = candidates(region, available, sourceGraph, targetGraph);
            var next = new ArrayList<Hypothesis>();
            for (var hypothesis : beam) {
                next.add(new Hypothesis(hypothesis.matches, hypothesis.cost + OMIT_COST));
                for (var match : candidates) {
                    double topology = topologyCost(hypothesis, match, sourceGraph, targetGraph);
                    if (!Double.isFinite(topology)) continue;
                    var matches = new ArrayList<>(hypothesis.matches);
                    matches.add(match);
                    next.add(new Hypothesis(List.copyOf(matches), hypothesis.cost + match.cost() + topology));
                }
            }
            beam = next.stream().sorted(Comparator.comparingDouble(Hypothesis::cost)).limit(BEAM_SIZE).toList();
        }
        return beam;
    }

    private static List<BodyRegionMatcher.MatchPair> candidates(BodyRegionMatcher.SourceRegion region,
                                                                 List<BodyRegionMatcher.TargetPart> target,
                                                                 Graph sourceGraph, Graph targetGraph) {
        var matches = new ArrayList<BodyRegionMatcher.MatchPair>();
        for (var part : target) {
            double sx = region.normCenter().x(), tx = part.normCenter().x();
            if (Math.abs(sx) > .12 && Math.abs(tx) > .12 && sx * tx < 0) continue;
            double center = region.normCenter().subtract(part.normCenter()).length();
            double size = region.normSize().subtract(part.normSize()).length();
            int sourceBranches = sourceGraph.branches.get(region.rootJoint());
            int targetBranches = targetGraph.branches.get(part.jointId());
            double missingBranchCost = .16 * Math.max(0, Math.min(sourceBranches, 3) - targetBranches);
            double cost = center + .5 * size + missingBranchCost;
            if (cost <= OMIT_COST) {
                matches.add(new BodyRegionMatcher.MatchPair(region.rootJoint(), region.distalJoint(),
                    part.jointId(), cost, center, size, true));
            }
        }
        return matches.stream().sorted(Comparator.comparingDouble(BodyRegionMatcher.MatchPair::cost))
            .limit(CANDIDATES_PER_REGION).toList();
    }

    private static double topologyCost(Hypothesis prefix, BodyRegionMatcher.MatchPair match,
                                       Graph source, Graph target) {
        int nearest = Integer.MAX_VALUE;
        double nearestCost = 0, collapsedBranches = 0;
        for (var earlier : prefix.matches) {
            if (earlier.targetJoint().equals(match.targetJoint())) return Double.POSITIVE_INFINITY;
            int sourceDistance = source.distance(earlier.sourceRoot(), match.sourceRoot());
            int targetDistance = target.distance(earlier.targetJoint(), match.targetJoint());
            int reverse = target.distance(match.targetJoint(), earlier.targetJoint());
            if (sourceDistance > 0 && reverse > 0) return Double.POSITIVE_INFINITY;
            if (sourceDistance == 0) {
                if (targetDistance > 0 || reverse > 0) collapsedBranches = .23;
            } else if (sourceDistance < nearest) {
                nearest = sourceDistance;
                nearestCost = targetDistance == 0 ? .28 : .07 * Math.min(4, Math.max(0, targetDistance - sourceDistance));
            }
        }
        return nearestCost + collapsedBranches;
    }
}
