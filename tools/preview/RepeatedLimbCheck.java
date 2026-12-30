package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Synthetic limb and accessory controls. No target labels used by the classifier. */
public final class RepeatedLimbCheck {
    private static Rig.Joint joint(String id,String parent) {
        var e=new Evidence(Evidence.Origin.AUTHORED,"control","synthetic repeated limb");
        return new Rig.Joint(id,id,Optional.ofNullable(parent),Rig.Role.JOINT,AffineTransform.IDENTITY,
            Evidence.Observation.present(Vec3.ZERO,e),e);
    }

    private static Rig reference(int branches,int length) {
        var joints=new ArrayList<Rig.Joint>();
        joints.add(joint("hub",null));
        for (int i=0;i<branches;i++) {
            String parent="hub";
            for (int j=0;j<length;j++) {
                String name="ref"+i+"_"+j;
                joints.add(joint(name,parent));
                parent=name;
            }
        }
        return new Rig(joints);
    }

    private static Rig run(boolean separate,boolean idleMotion,boolean orthogonal,boolean activeMount,
                           boolean fork,int span,int offset,WindowConsensus votes) {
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
                double speed=.08*Math.sin(.43*(t+offset-i));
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
        var rig=new Rig(joints);
        var test=new BranchExperiment(rig,"synthetic",owners,idle,active,Set.of());
        int rejected=(int)test.repeated().stream().filter(limbs::contains).count();
        long after=test.distinctHosts().stream().filter(limbs::contains).count();
        System.out.printf("NEGATIVE mounts=%s idle=%s alternateAxes=%s activeMount=%s fork=%s span=%d rejected=%d/8 guarded=%d/8%n",
            separate,idleMotion,orthogonal,activeMount,fork,span,rejected,after);
        if (!activeMount && after!=0) throw new AssertionError("passive mount guard");
        if ((!separate || !idleMotion) && rejected!=0) throw new AssertionError("sibling or inactive tips");
        if (votes!=null) test.vote(votes);
        return rig;
    }

    // Isolate the protection stage. Four identical two-link accessory chains are
    // already detected; only the availability of another mobile route changes.
    private static void accessories(boolean activeSibling) {
        var joints=new ArrayList<Rig.Joint>();
        var organs=new TreeSet<String>();
        var moving=new TreeSet<String>();
        joints.add(joint("hub",null));
        for (int i=0;i<4;i++) {
            String mount="m"+i;
            joints.add(joint(mount,"hub"));
            joints.add(joint("x"+i,mount));
            joints.add(joint("y"+i,"x"+i));
            joints.add(joint("p"+i,mount));
            joints.add(joint("q"+i,"p"+i));
            organs.add("x"+i);
            organs.add("y"+i);
            if (activeSibling) moving.add("q"+i);
        }
        moving.addAll(organs);
        var target=new Rig(joints);
        var votes=new WindowConsensus();
        for (int i=0;i<5;i++) votes.add(organs,moving);
        var hypotheses=votes.hypotheses(2,target,reference(4,2));
        if (hypotheses.size()!=(activeSibling?1:2) || !hypotheses.contains(organs))
            throw new AssertionError("lost accessory alternative");
        System.out.println("HYPOTHESES activeSibling="+activeSibling+" kept="+hypotheses.size());
        int released=organs.size()-votes.guard(2,target,reference(4,2)).size();
        System.out.printf("ACCESSORY activeSibling=%s falseRelease=%d/8%n",activeSibling,released);
        // Characterize the known ambiguity, not an acceptance test for correctness.
        if (released!=(activeSibling?0:8)) throw new AssertionError("accessory control changed");
    }

    public static void main(String[] args) {
        accessories(false);
        accessories(true);
        for (int span:new int[]{16,24,32}) {
            run(false,true,false,false,false,span,0,null);
            run(true,false,false,false,false,span,0,null);
            run(true,true,false,false,false,span,0,null);
            run(true,true,true,false,false,span,0,null);
            run(true,true,false,true,false,span,0,null);
            run(true,true,false,true,true,span,0,null);
        }
        for (boolean fork:new boolean[]{false,true}) {
            var votes=new WindowConsensus();
            Rig target=null;
            for (int span:new int[]{16,24}) for (int start=0;start+span<=32;start+=8)
                target=run(true,true,false,fork,fork,span,start,votes);
            if (!votes.hypotheses(2,target,reference(4,2)).contains(Set.of()))
                throw new AssertionError("lost limb alternative");
            int full=votes.guard(2,target,reference(4,2)).size();
            int narrow=votes.guard(2,target,reference(2,2)).size();
            int shallow=votes.guard(2,target,reference(4,1)).size();
            System.out.printf("FORK active=%s raw=%d full=%d narrow=%d shallow=%d%n",
                fork,votes.mask(2).size(),full,narrow,shallow);
            if (votes.mask(2).size()!=8 || full!=0 || narrow!=8 || shallow!=8)
                throw new AssertionError("branch guard control");
        }
    }
}
