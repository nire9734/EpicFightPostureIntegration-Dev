package dev.nire9734.epicfightposture.animation.core;

import java.util.Objects;
import java.util.Optional;

/** Provenance of a value or missing observation; not an execution/admission certificate. */
public record Evidence(Origin origin, String provider, String detail) {
    public enum Origin { AUTHORED, INFERRED, VIRTUAL, UNKNOWN }

    public Evidence {
        Objects.requireNonNull(origin);
        requireId(provider,"provider");
        requireId(detail,"detail");
    }

    static String requireId(String value,String field) {
        if (value==null || value.isBlank()) throw new IllegalArgumentException("missing "+field);
        return value;
    }

    /** T is an immutable value in the core model (e.g. Vec3, String, Mesh).
     * ABSENT means observed not present; UNKNOWN means not established. */
    public record Observation<T>(State state, Optional<T> value, Evidence evidence) {
        public enum State { PRESENT, ABSENT, UNKNOWN }
        public Observation {
            Objects.requireNonNull(state); Objects.requireNonNull(value); Objects.requireNonNull(evidence);
            if ((state==State.PRESENT)!=value.isPresent())
                throw new IllegalArgumentException("observation state/value mismatch");
        }
        public static <T> Observation<T> present(T value,Evidence evidence) {
            return new Observation<>(State.PRESENT,Optional.of(value),evidence);
        }
        public static <T> Observation<T> absent(Evidence evidence) {
            return new Observation<>(State.ABSENT,Optional.empty(),evidence);
        }
        public static <T> Observation<T> unknown(Evidence evidence) {
            return new Observation<>(State.UNKNOWN,Optional.empty(),evidence);
        }
    }
}
