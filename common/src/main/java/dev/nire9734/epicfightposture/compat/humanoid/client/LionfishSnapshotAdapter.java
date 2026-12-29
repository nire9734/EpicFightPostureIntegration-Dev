package dev.nire9734.epicfightposture.compat.humanoid.client;

import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedEntityModel;
import com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox;
import com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart;
import dev.nire9734.epicfightposture.animation.core.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import java.util.*;

/** Read-only Lionfish capture, using the existing default-pose source contract. */
public final class LionfishSnapshotAdapter {
    public static ModelSnapshot capture(AdvancedEntityModel<?> model,String id,Evidence.Observation<String> variant,long generation) {
        Evidence e=RawCubeGeometry.evidence("lionfish","default bind pose and ModelBox quads; source pixels, canonical blocks");
        SnapshotCapture out=new SnapshotCapture("lionfish",id,variant,generation,ModelPartSnapshotAdapter.FRAME,e);
        List<AdvancedModelBox> parts=new ArrayList<>();
        Set<AdvancedModelBox> expected=Collections.newSetFromMap(new IdentityHashMap<>());
        for(AdvancedModelBox p:model.getAllParts()) {
            if(p==null||!expected.add(p)) throw new IllegalArgumentException("null or duplicate Lionfish part");
            parts.add(p);
        }
        Set<AdvancedModelBox> visited=Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            int roots=0;
            for(AdvancedModelBox p:parts) if(p.getParent()==null)
                walk(p,"r"+roots++,null,new Matrix4f(),out,visited,e);
            if(!visited.containsAll(expected)) throw new IllegalArgumentException("unreachable Lionfish part");
            return out.finish();
        } catch(ReflectiveOperationException ex) {
            throw new IllegalArgumentException("Lionfish cube schema unavailable",ex);
        }
    }
    private static void walk(AdvancedModelBox p,String id,String parent,Matrix4f parentMatrix,
                             SnapshotCapture out,Set<AdvancedModelBox> visited,Evidence e) throws ReflectiveOperationException {
        if(!visited.add(p)) throw new IllegalArgumentException("shared/cyclic Lionfish part");
        if(p.defaultscaleX==0&&p.defaultscaleY==0&&p.defaultscaleZ==0)
            throw new IllegalArgumentException("Lionfish default pose not established for part: "
                + id + " (" + (p.boxName==null?"":p.boxName) + "); part may be omitted from getAllParts()");
        var b=LionfishSourceRigAdapter.bindValues(p);
        if(p.defaultOffsetX!=0||p.defaultOffsetY!=0||p.defaultOffsetZ!=0)
            throw new IllegalArgumentException("Lionfish nonzero default offset requires verified provider transform");
        // Existing source/bake adapters use a shared child-scale convention; non-unit
        // scale not inherited by children requires the provider-specific compensation contract.
        if((b.scaleX()!=1||b.scaleY()!=1||b.scaleZ()!=1)&&p.childModels!=null&&!p.childModels.isEmpty()&&!p.scaleChildren)
            throw new IllegalArgumentException("Lionfish scaled parent requires verified child-scale contract");
        Matrix4f m=new Matrix4f(parentMatrix).translate(b.positionX(),b.positionY(),b.positionZ())
                .rotate(new Quaternionf().rotationZYX(b.rotationZ(),b.rotationY(),b.rotationX()))
                .scale(b.scaleX(),b.scaleY(),b.scaleZ());
        AffineTransform bind=RawCubeGeometry.affine(m);
        out.joint(id,p.boxName==null?"":p.boxName,parent,bind,e);
        if(p.cubeList==null) throw new IllegalArgumentException("Lionfish cube list unavailable");
        for(var cube:p.cubeList) RawCubeGeometry.cube(out,id,cube,bind,true,e);
        if(p.childModels!=null) {
            int i=0;
            for(BasicModelPart child:p.childModels) {
                if(!(child instanceof AdvancedModelBox box)||box.getParent()!=p)
                    throw new IllegalArgumentException("unsupported Lionfish child");
                walk(box,id+"/"+i++,id,m,out,visited,e);
            }
        }
    }
    /**
     * Captures the complete reachable AdvancedModelBox tree starting from model.root()
     * (plus any roots listed by getAllParts()), guarding against manual getAllParts()
     * implementations that omit child boxes. Never guesses uninitialized default poses.
     */
    public static ModelSnapshot captureFullTree(AdvancedEntityModel<?> model,String id,Evidence.Observation<String> variant,long generation) {
        Evidence e=RawCubeGeometry.evidence("lionfish","full reachable childModels tree; default bind pose and ModelBox quads; source pixels, canonical blocks");
        SnapshotCapture out=new SnapshotCapture("lionfish",id,variant,generation,ModelPartSnapshotAdapter.FRAME,e);
        Set<AdvancedModelBox> roots=Collections.newSetFromMap(new IdentityHashMap<>());
        if(model.root() instanceof AdvancedModelBox rb) {
            while(rb.getParent()!=null) rb=rb.getParent();
            roots.add(rb);
        }
        for(AdvancedModelBox p:model.getAllParts()) {
            if(p!=null && p.getParent()==null) roots.add(p);
        }
        if(roots.isEmpty()) throw new IllegalArgumentException("Lionfish model exposes no reachable root");
        Set<AdvancedModelBox> visited=Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            int ri=0;
            for(AdvancedModelBox r:roots)
                walk(r,"r"+ri++,null,new Matrix4f(),out,visited,e);
            return out.finish();
        } catch(ReflectiveOperationException ex) {
            throw new IllegalArgumentException("Lionfish cube schema unavailable",ex);
        }
    }

    private LionfishSnapshotAdapter() {}
}
