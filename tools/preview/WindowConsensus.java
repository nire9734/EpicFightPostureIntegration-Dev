package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.Rig;
import java.util.*;

/** Aggregate exclusion evidence only. No absence claim follows from a quiet window. */
final class WindowConsensus {
    private final Map<String,Integer> votes=new TreeMap<>();
    private final Set<String> moving=new TreeSet<>();
    private int windows;

    void add(Set<String> repeated,Set<String> active) {
        windows++;
        moving.addAll(active);
        for (String id:repeated) votes.merge(id,1,Integer::sum);
    }

    Set<String> mask(int threshold) {
        if (threshold<1 || threshold>windows) throw new IllegalArgumentException("window count");
        var ids=new TreeSet<String>();
        votes.forEach((id,n)->{ if (n>=threshold) ids.add(id); });
        return ids;
    }

    private static int depth(Rig rig,String id,Set<String> included) {
        if (included!=null && !included.contains(id)) return 0;
        int max=0;
        for (var child:rig.children().get(id)) max=Math.max(max,depth(rig,child,included));
        return 1+max;
    }

    private static boolean mobile(Rig rig,String id,Set<String> active) {
        if (active.contains(id)) return true;
        for (var c:rig.children().get(id)) if (mobile(rig,c,active)) return true;
        return false;
    }

    private static void release(Rig rig,String id,Set<String> result) {
        if (result.remove(id)) for (var c:rig.children().get(id)) release(rig,c,result);
    }

    // A repeated subtree can be a primary limb if it is the sole mobile continuation
    // on a separate route from a fork, and reference branches can cover the paths.
    Set<String> guard(int threshold,Rig target,Rig reference) {
        var blocked=mask(threshold);
        var result=new TreeSet<>(blocked);
        var roots=blocked.stream().filter(id->target.byId().get(id).parentId().filter(blocked::contains).isEmpty()).toList();
        for (String fork:target.parentFirst()) {
            if (target.children().get(fork).size()<2) continue;
            var routes=new TreeMap<String,String>();
            for (String id:roots) {
                String child=id;
                for (String p=parent(target,child);p!=null;p=parent(target,child)) {
                    if (p.equals(fork)) { routes.put(child,id); break; }
                    boolean other=false;
                    for (var sibling:target.children().get(p))
                        if (!sibling.equals(child) && mobile(target,sibling,moving)) other=true;
                    if (other) break;
                    child=p;
                }
            }
            if (routes.size()<2) continue;
            var lengths=routes.values().stream().map(id->depth(target,id,blocked)).sorted(Comparator.reverseOrder()).toList();
            for (var ref:reference.parentFirst()) {
                if (reference.children().get(ref).size()<routes.size()) continue;
                var available=reference.children().get(ref).stream().map(c->depth(reference,c,null))
                    .sorted(Comparator.reverseOrder()).toList();
                boolean cover=true;
                for (int i=0;i<lengths.size();i++) if (available.get(i)<lengths.get(i)) cover=false;
                if (cover) {
                    for (String r:routes.values()) release(target,r,result);
                    break;
                }
            }
        }
        return result;
    }

    // Each set is an exclusion mask, not an assignment. Keep both when a reference
    // fork fits but observed mobile competitors do not settle the ambiguity.
    List<Set<String>> hypotheses(int threshold,Rig target,Rig reference) {
        var organs=mask(threshold);
        var limbs=guard(threshold,target,reference);
        return organs.equals(limbs)?List.of(organs):List.of(organs,limbs);
    }

    private static String parent(Rig rig,String id) {
        return rig.byId().get(id).parentId().orElse(null);
    }
}
