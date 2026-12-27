package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** One-shot input collector. All inputs use one source model frame, in source units.
 * No semantic joints, clipping, vertex welding or fabricated geometry. */
public final class SnapshotCapture {
    private final String provider, modelId;
    private final Evidence.Observation<String> variant;
    private final long generation;
    private final CoordinateFrame frame;
    private final Evidence source;
    private final List<Rig.Joint> joints = new ArrayList<>();
    private final Map<String, AffineTransform> modelBinds = new LinkedHashMap<>();
    private final List<Mesh.Vertex> vertices = new ArrayList<>();
    private final List<Mesh.Face> faces = new ArrayList<>();
    private boolean finished;

    public SnapshotCapture(String provider, String modelId, Evidence.Observation<String> variant,
                           long generation, CoordinateFrame frame, Evidence source) {
        this.provider=Evidence.requireId(provider,"provider");
        this.modelId=Evidence.requireId(modelId,"model");
        this.variant=Objects.requireNonNull(variant);
        this.generation=generation;
        this.frame=Objects.requireNonNull(frame);
        this.source=Objects.requireNonNull(source);
    }

    /** Parent precedes children; supplied model bind is pivot-centred in source model space. */
    public void joint(String id, String name, String parent, AffineTransform sourceBind, Evidence evidence) {
        checkOpen();
        if(joints.size()>=512)throw new IllegalArgumentException("snapshot joint budget");
        if(modelBinds.containsKey(id)) throw new IllegalArgumentException("duplicate node "+id);
        AffineTransform model=frame.toCanonicalModel(sourceBind);
        AffineTransform local=model;
        if(parent!=null) {
            AffineTransform p=modelBinds.get(parent);
            if(p==null) throw new IllegalArgumentException("missing parent "+parent);
            local=p.inverse().multiply(model);
        }
        Rig.Joint joint=new Rig.Joint(id,name,Optional.ofNullable(parent),
                parent==null?Rig.Role.COMPONENT_ROOT:Rig.Role.JOINT,local,
                Evidence.Observation.present(local.translation(),evidence),evidence);
        joints.add(joint);
        modelBinds.put(id,model);
    }

    public record Corner(Vec3 position, Evidence.Observation<Vec3> normal,
                         Evidence.Observation<List<Mesh.Uv>> uv) {
        public Corner {
            Objects.requireNonNull(position); Objects.requireNonNull(normal); Objects.requireNonNull(uv);
            uv=new Evidence.Observation<>(uv.state(),uv.value().map(List::copyOf),uv.evidence());
        }
    }

    /** Each source corner is distinct; retain face order and UV seams. Rigid ownership is
     * observed from the source hierarchy; explicit generated weight is marked inferred. */
    public void face(String owner, List<Corner> corners, Evidence.Observation<String> material,
                     Evidence.Observation<String> layer, Evidence evidence) {
        checkOpen();
        if(!modelBinds.containsKey(owner)) throw new IllegalArgumentException("unknown face owner "+owner);
        if(faces.size()>=100_000||corners.size()>200_000-vertices.size())throw new IllegalArgumentException("snapshot geometry budget");
        if(corners.size()<3) throw new IllegalArgumentException("invalid face size");
        List<Integer> indices=new ArrayList<>();
        List<Mesh.Vertex> pending=new ArrayList<>();
        Evidence inferred=new Evidence(Evidence.Origin.INFERRED,provider,"unit rigid skin from observed part ownership");
        Evidence unknown=new Evidence(Evidence.Origin.UNKNOWN,provider,"vertex color not exposed by cube geometry");
        Mesh.Skin skin=new Mesh.Skin(Mesh.Skin.Kind.RIGID,List.of(new Mesh.Influence(owner,1)),inferred);
        for(Corner c:corners) {
            var n=c.normal();
            var converted=new Evidence.Observation<>(n.state(),n.value().map(frame.basis()::transformNormal),n.evidence());
            indices.add(vertices.size()+pending.size());
            pending.add(new Mesh.Vertex(frame.toCanonicalPoint(c.position()),converted,c.uv(),
                    Evidence.Observation.unknown(unknown),skin,evidence));
        }
        if(frame.reversesHandedness()) Collections.reverse(indices);
        Mesh.Face face=new Mesh.Face(indices,Evidence.Observation.present(owner,evidence),material,layer,evidence);
        vertices.addAll(pending);
        faces.add(face);
    }

    public ModelSnapshot finish() {
        checkOpen(); finished=true;
        Rig rig=new Rig(joints);
        Mesh mesh=new Mesh(rig,vertices,faces,source);
        return new ModelSnapshot(provider,modelId,variant,generation,Evidence.Observation.present(frame,source),
                rig,Evidence.Observation.present(mesh,source),source);
    }

    private void checkOpen() { if(finished) throw new IllegalStateException("capture already finished"); }
}
