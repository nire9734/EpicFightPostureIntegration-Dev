package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Immutable observed comparison; neither a retarget plan nor an eligibility decision. */
public record RigMatch(SnapshotFingerprint source, SnapshotFingerprint target,
                       boolean exactRig, Scale scale, List<Node> sourceNodes,List<Node> targetNodes,
                       List<Pair> mapping, Component hierarchy,Component position,Component ratio,
                       Component coverage, OptionalDouble total, List<String> notes) {
    public enum State { MATCHED, SOURCE_ONLY, TARGET_ONLY, AMBIGUOUS, INFERRED, CONFLICT, UNKNOWN, MANAGEMENT_ROOT }
    public enum ScaleKind { MESH_AABB, RIG_AABB, UNKNOWN }
    public record Scale(ScaleKind kind,OptionalDouble sourceDiagonal,OptionalDouble targetDiagonal,String reason) {
        public Scale { Objects.requireNonNull(kind);Objects.requireNonNull(sourceDiagonal);Objects.requireNonNull(targetDiagonal);Objects.requireNonNull(reason); }
    }
    /** Candidate IDs are on the other rig; an empty list does not mean a fabricated match. */
    public record Node(String id,State state,List<String> candidates,boolean unmatchedPossible,String reason) {
        public Node { Objects.requireNonNull(id);Objects.requireNonNull(state);candidates=List.copyOf(candidates);Objects.requireNonNull(reason); }
    }
    /** Root means structural component root, not a certified animation/motion root. */
    public record Pair(String sourceId,String targetId,boolean root,List<String> sourceSkipped,
                       List<String> targetSkipped,OptionalDouble localWeight,List<String> evidence) {
        public Pair { Objects.requireNonNull(sourceId);Objects.requireNonNull(targetId);
            sourceSkipped=List.copyOf(sourceSkipped);targetSkipped=List.copyOf(targetSkipped);
            Objects.requireNonNull(localWeight);evidence=List.copyOf(evidence); }
    }
    /** Value is absent when no comparable samples exist. Coverage denominator counts
     * both rigs, numerator counts each confirmed pair twice (confirmed lower bound). */
    public record Component(OptionalDouble value,int samples,int possible,String reason) {
        public Component { Objects.requireNonNull(value);Objects.requireNonNull(reason);
            if(samples<0||possible<samples)throw new IllegalArgumentException("component counts");
            value.ifPresent(v->{if(!Double.isFinite(v)||v<0||v>1)throw new IllegalArgumentException("component range");}); }
    }
    public RigMatch {
        Objects.requireNonNull(source);Objects.requireNonNull(target);Objects.requireNonNull(scale);
        sourceNodes=List.copyOf(sourceNodes);targetNodes=List.copyOf(targetNodes);mapping=List.copyOf(mapping);
        Objects.requireNonNull(hierarchy);Objects.requireNonNull(position);Objects.requireNonNull(ratio);
        Objects.requireNonNull(coverage);Objects.requireNonNull(total);notes=List.copyOf(notes);
    }
}

