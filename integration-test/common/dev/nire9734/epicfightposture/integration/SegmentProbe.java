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
        Map<String,String> aliases=Map.of("Arm_R","right_arm","Arm_L","left_arm","Thigh_R","right_leg","Thigh_L","left_leg","Head","head","Torso","body");
        int found=0;
        for(var e:new TreeMap<>(aliases).entrySet()){
            var s=source.rig().joints().stream().filter(j->j.name().equalsIgnoreCase(e.getKey())).toList();
            var t=target.rig().joints().stream().filter(j->j.name().equalsIgnoreCase(e.getValue())).toList();
            if(s.size()!=1||t.size()!=1)continue;
            var sj=s.get(0);var tj=t.get(0);
            var sp=source.rig().modelBind().get(sj.id()).translation();var tp=target.rig().modelBind().get(tj.id()).translation();
            boolean side=Math.abs(sp.x())>1e-4&&Math.abs(tp.x())>1e-4?Math.signum(sp.x())==Math.signum(tp.x()):false;
            var node=match.sourceNodes().stream().filter(n->n.id().equals(sj.id())).findFirst().orElseThrow();
            boolean candidate=node.candidates().contains(tj.id());
            if(candidate)found++;
            boolean confirmed=match.mapping().stream().anyMatch(p->p.sourceId().equals(sj.id())&&p.targetId().equals(tj.id()));
            System.out.println("[EFPI-INTEGRATION] SEGMENT_HYPOTHESIS "+sj.name()+"->"+tj.name()+" candidate="+candidate+" lateralAgreement="+side+" confirmed="+confirmed);
        }
        long wrong=match.mapping().stream().filter(p->{
            String a=source.rig().byId().get(p.sourceId()).name(),b=target.rig().byId().get(p.targetId()).name();
            return a.startsWith("Thigh_")&&(b.equals("head")||b.equals("arms"));
        }).count();
        System.out.println("[EFPI-INTEGRATION] GLOBAL_CHECK candidates="+found+"/6 wrong="+wrong+" confirmed="+match.mapping().size());
        if(wrong!=0||found!=6)throw new IllegalStateException("global segment candidate regression");
        for(var j:target.rig().joints())if(target.rig().children().get(j.id()).isEmpty()){
            var t=TerminalGeometry.inspect(target,j.id());
            System.out.println("[EFPI-INTEGRATION] TERMINAL "+j.id()+" candidate="+t.candidate()+" independent="+t.independent()+" reason="+t.reason());
        }
        var bind=RigAugmenter.augment(target,List.of(new RigAugmenter.Request(RigAugmenter.Action.GUARD_BREAK,"identity-audit",target,RigMatcher.compare(target,target),List.of())));
        var skin=MeshSkinner.build(target,bind);
        System.out.println("[EFPI-INTEGRATION] TERMINAL_BIND_BASELINE "+skin.status()+" metrics="+skin.metrics()+" reason="+skin.reason());
        if(skin.status()!=MeshSkinner.Status.SUCCESS)throw new IllegalStateException("target identity bind regression");
        if(match.total().isPresent())throw new IllegalStateException("hypotheses promoted"); 
    }
}

