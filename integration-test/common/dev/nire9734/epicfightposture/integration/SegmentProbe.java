package dev.nire9734.epicfightposture.integration;
import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Alternative global segment evidence audit, never writes confirmed pairs. */
final class SegmentProbe {
    static void run(ModelSnapshot source,ModelSnapshot target,RigMatch match){
        for(var model:List.of(source,target)){
            for(var j:model.rig().joints()){
                var p=model.rig().modelBind().get(j.id()).translation();
                var node=(model==source?match.sourceNodes():match.targetNodes()).stream().filter(n->n.id().equals(j.id())).findFirst().orElseThrow();
                var verts=new ArrayList<Vec3>();int faces=0;
                if(model.mesh().value().isPresent()){
                    var mesh=model.mesh().value().orElseThrow();
                    for(var f:mesh.faces())if(f.ownerJoint().value().filter(j.id()::equals).isPresent()){
                        faces++;for(int v:f.indices())verts.add(mesh.vertices().get(v).position());
                    }
                }
                String bounds="UNKNOWN";
                if(!verts.isEmpty()){
                    double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
                    for(var v:verts){minX=Math.min(minX,v.x());minY=Math.min(minY,v.y());minZ=Math.min(minZ,v.z());maxX=Math.max(maxX,v.x());maxY=Math.max(maxY,v.y());maxZ=Math.max(maxZ,v.z());}
                    bounds=new Vec3(minX,minY,minZ)+".."+new Vec3(maxX,maxY,maxZ);
                }
                System.out.println("[EFPI-INTEGRATION] SEGMENT "+(model==source?"source":"target")+" "+j.id()+" name="+j.name()+" parent="+j.parentId()+" pivot="+p+" local="+j.localBind()+" faces="+faces+" bounds="+bounds+" node="+node);
            }
        }
        for(var pair:match.mapping())System.out.println("[EFPI-INTEGRATION] SEGMENT_PAIR "+pair);
        // Compare proximal arm/leg/head/torso hypotheses across hierarchy instead of
        // only sibling branches. Require side agreement as an observation, not a match.
        Map<String,String> aliases=Map.of("Arm_R","right_arm","Arm_L","left_arm","Leg_R","right_leg","Leg_L","left_leg","Head","head","Torso","body");
        for(var e:new TreeMap<>(aliases).entrySet()){
            var s=source.rig().joints().stream().filter(j->j.name().equalsIgnoreCase(e.getKey())).toList();
            var t=target.rig().joints().stream().filter(j->j.name().equalsIgnoreCase(e.getValue())).toList();
            if(s.size()!=1||t.size()!=1)continue;
            var sj=s.get(0);var tj=t.get(0);
            var sp=source.rig().modelBind().get(sj.id()).translation();var tp=target.rig().modelBind().get(tj.id()).translation();
            boolean side=Math.abs(sp.x())>1e-4&&Math.abs(tp.x())>1e-4?Math.signum(sp.x())==Math.signum(tp.x()):false;
            System.out.println("[EFPI-INTEGRATION] SEGMENT_HYPOTHESIS "+sj.name()+"->"+tj.name()+" source="+sp+" target="+tp+" lateralAgreement="+side+" confirmed=false distalGeometry=UNPROVEN");
        }
    }
}
