package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Immutable canonical bind-model-space geometry. Polygon order, vertex splits/seams,
 * multiple UVs, geometry ownership and authored weights are retained, not regenerated.
 * No renderer/GPU limits or triangulation are assumed at this layer.
 */
public final class Mesh {
    public record Uv(double u,double v) {
        public Uv { Vec3.finite(u); Vec3.finite(v); }
    }
    public record Color(double r,double g,double b,double a) {
        public Color { Vec3.finite(r); Vec3.finite(g); Vec3.finite(b); Vec3.finite(a); }
    }
    public record Influence(String jointId,double weight) {
        public Influence {
            Evidence.requireId(jointId,"weight joint");
            if(!Double.isFinite(weight) || weight<0 || weight>1)
                throw new IllegalArgumentException("invalid skin weight");
        }
    }
    public record Skin(Kind kind,List<Influence> influences,Evidence evidence) {
        public enum Kind { WEIGHTED, RIGID, UNSKINNED, UNKNOWN }
        // Absolute roundoff allowance for normalized imported floating point weights.
        // Never renormalize or truncate the provided influences.
        private static final double SUM_TOLERANCE=1e-6;
        public Skin {
            Objects.requireNonNull(kind); Objects.requireNonNull(evidence);
            influences=List.copyOf(influences);
            if(kind==Kind.UNKNOWN || kind==Kind.UNSKINNED) {
                if(!influences.isEmpty()) throw new IllegalArgumentException("unbound skin contains weights");
            } else {
                Set<String> ids=new HashSet<>();
                double sum=0;
                for(Influence i:influences) {
                    if(!ids.add(i.jointId())) throw new IllegalArgumentException("duplicate skin joint");
                    sum+=i.weight();
                }
                if(influences.isEmpty() || Math.abs(sum-1)>SUM_TOLERANCE)
                    throw new IllegalArgumentException("skin weights do not sum to one");
                if(kind==Kind.RIGID && (influences.size()!=1 || influences.get(0).weight()!=1))
                    throw new IllegalArgumentException("rigid skin must have one unit weight");
            }
        }
    }
    public record Vertex(Vec3 position,Evidence.Observation<Vec3> normal,
                         Evidence.Observation<List<Uv>> uvSets,Evidence.Observation<Color> color,
                         Skin skin,Evidence evidence) {
        public Vertex {
            Objects.requireNonNull(position); Objects.requireNonNull(normal); Objects.requireNonNull(uvSets);
            Objects.requireNonNull(color); Objects.requireNonNull(skin); Objects.requireNonNull(evidence);
            uvSets=new Evidence.Observation<>(uvSets.state(),uvSets.value().map(List::copyOf),uvSets.evidence());
        }
    }
    public record Face(List<Integer> indices,Evidence.Observation<String> ownerJoint,
                       Evidence.Observation<String> material,Evidence.Observation<String> textureLayer,
                       Evidence evidence) {
        public Face {
            indices=List.copyOf(indices);
            Objects.requireNonNull(ownerJoint); Objects.requireNonNull(material);
            Objects.requireNonNull(textureLayer); Objects.requireNonNull(evidence);
            if(indices.size()<3) throw new IllegalArgumentException("face has fewer than three vertices");
            ownerJoint.value().ifPresent(id->Evidence.requireId(id,"geometry owner"));
            material.value().ifPresent(id->Evidence.requireId(id,"material"));
            textureLayer.value().ifPresent(id->Evidence.requireId(id,"texture layer"));
        }
    }

    private final Rig rig;
    private final List<Vertex> vertices;
    private final List<Face> faces;
    private final Evidence evidence;

    public Mesh(Rig rig,List<Vertex> vertices,List<Face> faces,Evidence evidence) {
        this.rig=Objects.requireNonNull(rig);
        this.vertices=List.copyOf(vertices); this.faces=List.copyOf(faces);
        this.evidence=Objects.requireNonNull(evidence);
        for(Vertex vertex:this.vertices) {
            for(Influence influence:vertex.skin().influences()) checkJoint(influence.jointId());
        }
        for(Face face:this.faces) {
            for(int index:face.indices()) if(index<0 || index>=this.vertices.size())
                throw new IllegalArgumentException("mesh index out of bounds: "+index);
            face.ownerJoint().value().ifPresent(this::checkJoint);
        }
    }

    private void checkJoint(String id) {
        if(!rig.byId().containsKey(id)) throw new IllegalArgumentException("unknown mesh joint: "+id);
    }
    public Rig rig() { return rig; }
    public List<Vertex> vertices() { return vertices; }
    public List<Face> faces() { return faces; }
    public Evidence evidence() { return evidence; }
}
