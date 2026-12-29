package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** All four branches are load-bearing limbs by construction. No target labels used by the classifier. */
public final class RepeatedLimbCheck {
    private static Rig.Joint joint(String id,String parent) {
        var e=new Evidence(Evidence.Origin.AUTHORED,"control","synthetic repeated limb");
        return new Rig.Joint(id,id,Optional.ofNullable(parent),Rig.Role.JOINT,AffineTransform.IDENTITY,
            Evidence.Observation.present(Vec3.ZERO,e),e);
    }

    static int run(boolean separate,boolean idleMotion,boolean orthogonal,boolean activeMount,boolean fork,int span) {
        var joints=new ArrayList<Rig.Joint>();
        joints.add(joint("root",null));
        var owners=new HashSet<String>();
        var idle=new HashMap<String,Vec3[]>();
        var limbs=new HashSet<String>();
        for (int i=0;i<4;i++) {
            String host="root",leg="leg"+i,tip="foot"+i;
            if (separate) {
                host="mount"+i;
                joints.add(joint(host,"root"));
                if (fork) joints.add(joint("socket"+i,host));
            }
            joints.add(joint(leg,host));
            joints.add(joint(tip,leg));
            owners.add(leg);
            owners.add(tip);
            limbs.add(leg);
            limbs.add(tip);
            var steps=new Vec3[span-1];
            for (int t=0;t<steps.length;t++) {
                double speed=.08*Math.sin(.43*(t-i));
                steps[t]=orthogonal && i%2==1 ? new Vec3(0,speed,0) : new Vec3(speed,0,0);
            }
            idle.put(tip,steps);
        }
        var active=new HashMap<String,Set<String>>();
        active.put("look",Set.of());
        var walk=new HashSet<>(limbs);
        if (activeMount) for (int i=0;i<4;i++) walk.add("mount"+i);
        active.put("walk",walk);
        active.put("neutral",idleMotion?limbs:Set.of());
        var test=new BranchExperiment(new Rig(joints),"synthetic",owners,idle,active,Set.of());
        int rejected=(int)test.repeated().stream().filter(limbs::contains).count();
        long after=test.distinctHosts().stream().filter(limbs::contains).count();
        System.out.printf("NEGATIVE mounts=%s idle=%s alternateAxes=%s activeMount=%s fork=%s span=%d rejected=%d/8 guarded=%d/8%n",
            separate,idleMotion,orthogonal,activeMount,fork,span,rejected,after);
        if (!activeMount && after!=0) throw new AssertionError("passive mount guard");
        return rejected;
    }

    public static void main(String[] args) {
        for (int span:new int[]{16,24,32}) {
            if (run(false,true,false,false,false,span)!=0 || run(true,false,false,false,false,span)!=0)
                throw new AssertionError("sibling or inactive tips");
            run(true,true,false,false,false,span);
            run(true,true,true,false,false,span);
            run(true,true,false,true,false,span);
            run(true,true,false,true,true,span);
        }
    }
}
