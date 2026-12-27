package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Immutable full absolute-local pose, bound to one immutable rig; no playback state/time. */
public final class Pose {
    private final Rig rig;
    private final Map<String,AffineTransform> local;
    private final Map<String,AffineTransform> model;

    public Pose(Rig rig,Map<String,AffineTransform> local) {
        this.rig=Objects.requireNonNull(rig);
        Map<String,AffineTransform> copy=new LinkedHashMap<>(local);
        model=rig.evaluate(copy);
        this.local=Collections.unmodifiableMap(copy);
    }

    public static Pose bind(Rig rig) {
        Map<String,AffineTransform> local=new LinkedHashMap<>();
        for(Rig.Joint j:rig.joints()) local.put(j.id(),j.localBind());
        return new Pose(rig,local);
    }

    /** Derive parent-relative local transforms from a complete model-space pose. */
    public static Pose fromModel(Rig rig,Map<String,AffineTransform> model) {
        Map<String,AffineTransform> copy=Map.copyOf(model);
        if(!copy.keySet().equals(rig.byId().keySet())) throw new IllegalArgumentException("pose joint set mismatch");
        Map<String,AffineTransform> local=new LinkedHashMap<>();
        for(String id:rig.parentFirst()) {
            Optional<String> parent=rig.byId().get(id).parentId();
            AffineTransform m=copy.get(id);
            local.put(id,parent.isPresent()?copy.get(parent.orElseThrow()).inverse().multiply(m):m);
        }
        return new Pose(rig,local);
    }

    public Rig rig() { return rig; }
    public Map<String,AffineTransform> local() { return local; }
    public Map<String,AffineTransform> model() { return model; }
}
