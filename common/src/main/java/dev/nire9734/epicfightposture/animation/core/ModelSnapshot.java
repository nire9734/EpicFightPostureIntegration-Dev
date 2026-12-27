package dev.nire9734.epicfightposture.animation.core;

import java.util.Objects;

/** Immutable canonical capture result; source frame is evidence, never silently guessed.
 * Unknown or absent mesh remains distinct from an observed empty mesh.
 * Fingerprinting and actual source capture belong to FOUNDATION.2. */
public record ModelSnapshot(String provider,String modelId,Evidence.Observation<String> variant,
                            long generation,Evidence.Observation<CoordinateFrame> sourceFrame,
                            Rig rig,Evidence.Observation<Mesh> mesh,Evidence evidence) {
    public ModelSnapshot {
        Evidence.requireId(provider,"model provider"); Evidence.requireId(modelId,"model id");
        Objects.requireNonNull(variant); Objects.requireNonNull(sourceFrame); Objects.requireNonNull(rig);
        Objects.requireNonNull(mesh); Objects.requireNonNull(evidence);
        if(generation<0) throw new IllegalArgumentException("negative generation");
        variant.value().ifPresent(v->Evidence.requireId(v,"variant"));
        mesh.value().ifPresent(m->{
            if(m.rig()!=rig) throw new IllegalArgumentException("mesh belongs to a different rig");
        });
    }
}
