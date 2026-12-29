package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.animation.core.*;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import java.util.*;

/** Dedicated read-only raw ModelPart capture; unlike the legacy bounds visitor,
 * traverses empty nodes and preserves actual cube corners rather than AABBs. */
public final class ModelPartSnapshotAdapter {
    static final CoordinateFrame FRAME=new CoordinateFrame(CoordinateFrame.Axis.NEG_X,
            CoordinateFrame.Axis.NEG_Y,CoordinateFrame.Axis.POS_Z,1.0/16,new Vec3(0,24,0));
    public static ModelSnapshot capture(HierarchicalModel<?> model,String id,Evidence.Observation<String> variant,long generation) {
        return capture(model.root(),id,variant,generation);
    }
    public static ModelSnapshot capture(ModelPart root,String id,Evidence.Observation<String> variant,long generation) {
        Evidence e=RawCubeGeometry.evidence("modelpart","initial PartPose and source cube faces; source pixels, canonical blocks");
        SnapshotCapture out=new SnapshotCapture("modelpart",id,variant,generation,FRAME,e);
        Set<ModelPart> visited=Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            walk(root,"r0","",null,new Matrix4f(),out,visited,e,false);
            return out.finish();
        } catch(ReflectiveOperationException ex) {
            throw new IllegalArgumentException("ModelPart cube/child schema unavailable: "+ex.getMessage(),ex);
        }
    }
    /** Opt-in capture reading each ModelPart's live PartPose (storePose()) after setupAnim,
     * for neutral-pose region analysis when unposed bakeLayer() collapses radial/articulated parts. */
    public static ModelSnapshot captureCurrentPose(ModelPart root,String id,Evidence.Observation<String> variant,long generation) {
        Evidence e=RawCubeGeometry.evidence("modelpart","live PartPose (post-setupAnim) and source cube faces; source pixels, canonical blocks");
        SnapshotCapture out=new SnapshotCapture("modelpart",id,variant,generation,FRAME,e);
        Set<ModelPart> visited=Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            walk(root,"r0","",null,new Matrix4f(),out,visited,e,true);
            return out.finish();
        } catch(ReflectiveOperationException ex) {
            throw new IllegalArgumentException("ModelPart cube/child schema unavailable: "+ex.getMessage(),ex);
        }
    }
    /** Provider-exposed disjoint roots; no fabricated shared model-space pivot. */
    public static ModelSnapshot captureParts(Map<String,ModelPart> roots,String id,Evidence.Observation<String> variant,long generation) {
        Evidence e=RawCubeGeometry.evidence("modelpart","initial PartPose and disjoint source cube roots; source pixels, canonical blocks");
        SnapshotCapture out=new SnapshotCapture("modelpart",id,variant,generation,FRAME,e);
        Set<ModelPart> visited=Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            for(var entry:new TreeMap<>(roots).entrySet()) {
                String name=entry.getKey();
                walk(entry.getValue(),"part/"+name.length()+":"+name,name,null,new Matrix4f(),out,visited,e,false);
            }
            return out.finish();
        } catch(ReflectiveOperationException ex) {
            throw new IllegalArgumentException("ModelPart cube/child schema unavailable: "+ex.getMessage(),ex);
        }
    }
    private static void walk(ModelPart part,String id,String name,String parent,Matrix4f parentMatrix,
                             SnapshotCapture out,Set<ModelPart> visited,Evidence e,boolean useCurrentPose) throws ReflectiveOperationException {
        if(!visited.add(Objects.requireNonNull(part))) throw new IllegalArgumentException("shared/cyclic ModelPart");
        PartPose p=Objects.requireNonNull(useCurrentPose?part.storePose():part.getInitialPose());
        // 1.20.1 PartPose has no scale. Non-unit live scale is not certified bind data.
        // Do not overwrite it or silently claim authored bind.
        if(part.xScale!=1||part.yScale!=1||part.zScale!=1)
            throw new IllegalArgumentException("non-unit ModelPart scale requires verified bind-scale source");
        Matrix4f m=new Matrix4f(parentMatrix).translate(p.x,p.y,p.z)
                .rotate(new Quaternionf().rotationZYX(p.zRot,p.yRot,p.xRot));
        AffineTransform bind=RawCubeGeometry.affine(m);
        out.joint(id,name,parent,bind,e);
        Object cubes=RawCubeGeometry.mapped(ModelPart.class,"cubes","f_104212_",List.class::isAssignableFrom).get(part);
        for(Object cube:(List<?>)cubes) RawCubeGeometry.cube(out,id,cube,bind,false,e);
        Object children=RawCubeGeometry.mapped(ModelPart.class,"children","f_104213_",Map.class::isAssignableFrom).get(part);
        // Map traversal has no authored sibling order; canonicalize names, retaining exact names and paths.
        TreeMap<String,ModelPart> ordered=new TreeMap<>();
        for(var entry:((Map<?,?>)children).entrySet()) ordered.put((String)entry.getKey(),(ModelPart)entry.getValue());
        for(var entry:ordered.entrySet()) {
            String child=entry.getKey();
            walk(entry.getValue(),id+"/"+child.length()+":"+child,child,id,m,out,visited,e,useCurrentPose);
        }
    }
    private ModelPartSnapshotAdapter() {}
}
