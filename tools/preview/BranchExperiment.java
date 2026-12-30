package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.BodyRegionMatcher.*;
import java.util.*;
import java.util.function.ToDoubleBiFunction;

/** Diagnostic branch hypotheses only. IDs are opaque; labels are used only when reporting results. */
final class BranchExperiment {
    enum Variant { UNGUARDED, SYNC, SPEED, PHASE, NO_OWNER, VISIBLE, FAN, EQUIPMENT, COMBINED, HOLD }
    record Peak(double similarity, int lag) {}

    // Relative rotation in the joint's own local basis, with shortest-arc sign.
    static Vec3 step(Quaternion a, Quaternion b) {
        var d = a.inverse().multiply(b);
        var v = new Vec3(d.x(),d.y(),d.z());
        double length = v.length();
        if (length < 1e-10) return Vec3.ZERO;
        return v.scale(Math.copySign(2*Math.atan2(length,Math.abs(d.w()))/length,d.w()));
    }

    // Uncentered normalized vector cross-correlation, allowing mirrored axes.
    // Suppress weak or very different energy responses and never wrap the clip.
    static Peak peak(Vec3[] a, Vec3[] b, boolean axes, int window) {
        Peak best = new Peak(0,0);
        for (int lag=-window; lag<=window; lag++) {
            double x=0,y=0,xy=0;
            int count=0;
            for (int t=0;t<a.length;t++) {
                int u=t+lag;
                if (u<0 || u>=b.length || a[t]==null || b[u]==null) continue;
                var l=a[t]; var r=b[u];
                x+=l.dot(l); y+=r.dot(r);
                xy+=axes ? l.dot(r) : l.length()*r.length();
                count++;
            }
            if (count*3<a.length*2 || Math.min(x,y)<1e-5 || Math.min(x,y)*4<Math.max(x,y)) continue;
            double value=Math.abs(xy)/Math.sqrt(x*y);
            if (value>best.similarity || (value==best.similarity && Math.abs(lag)<Math.abs(best.lag)))
                best=new Peak(value,lag);
        }
        return best;
    }

    private final Rig rig;
    private Set<String> detected;
    private final Set<String> distinctHosts=new TreeSet<>();
    private final Set<String> moving=new HashSet<>();
    private final Set<String> owners=new HashSet<>(), equipment=new TreeSet<>(), core=new TreeSet<>();
    private final Map<Variant,Set<String>> masks=new EnumMap<>(Variant.class);

    private String parent(String id) { return rig.byId().get(id).parentId().orElse(null); }

    private void include(Set<String> set,String id) {
        if (set.add(id)) for (String child:rig.children().get(id)) include(set,child);
    }

    // Preserve side branches. Climb a terminal's moving parent through serial links only.
    private String chain(String leaf,Set<String> moving,boolean ownership,boolean guard) {
        String root=parent(leaf);
        if (root==null || !moving.contains(root) || core.contains(root)) return null;
        if (guard && rig.children().get(root).stream().anyMatch(c->!c.equals(leaf) && moving.contains(c)))
            return null;
        int supported=owners.contains(leaf) ? 1 : 0;
        while (true) {
            if (owners.contains(root)) supported++;
            String p=parent(root);
            if (p==null || core.contains(p) || !moving.contains(p) || rig.children().get(p).size()!=1) break;
            root=p;
        }
        if (parent(root)==null || (ownership && supported<2)) return null;
        return root;
    }

    BranchExperiment(ModelSnapshot target, Map<String,Vec3[]> idle, Map<String,Set<String>> active,
                     Set<String> conditional) {
        this(target.rig(),target.modelId(),owned(target),idle,active,conditional);
    }

    private static Set<String> owned(ModelSnapshot target) {
        var ids=new HashSet<String>();
        for (var face:target.mesh().value().orElseThrow().faces()) face.ownerJoint().value().ifPresent(ids::add);
        return ids;
    }

    // Secondary control: ignore intervening passive mounts when testing for shared supports.
    private String host(String id) {
        String p=parent(id);
        while (parent(p)!=null && !moving.contains(p)) p=parent(p);
        return p;
    }
    Set<String> distinctHosts() { return Set.copyOf(distinctHosts); }

    Set<String> repeated() { return Set.copyOf(masks.get(Variant.PHASE)); }

    BranchExperiment(Rig input,String label,Set<String> faces,Map<String,Vec3[]> idle,
                     Map<String,Set<String>> active,Set<String> conditional) {
        rig=input;
        owners.addAll(faces);

        active.values().forEach(moving::addAll);
        // Positive functional anchor and its support path. Other joints can remain unresolved.
        for (String id:active.get("look")) for (String p=id;p!=null;p=parent(p)) core.add(p);
        for (var v:Variant.values()) masks.put(v,new TreeSet<>());
        for (String id:rig.parentFirst()) {
            if (core.contains(id)) continue;
            if (conditional.contains(id) && owners.contains(id)) masks.get(Variant.VISIBLE).add(id);
            // Compact fan of rigidly following mesh leaves: attachment hypothesis, not proof.
            var children=rig.children().get(id);
            long passive=children.stream().filter(c->owners.contains(c) && rig.children().get(c).isEmpty()
                && !moving.contains(c)).count();
            if (passive>=4 && passive*4>=children.size()*3 && children.stream().noneMatch(moving::contains))
                include(masks.get(Variant.FAN),id);
        }

        for (var v:List.of(Variant.UNGUARDED,Variant.SYNC,Variant.SPEED,Variant.PHASE,Variant.NO_OWNER)) {
            boolean ownership=v!=Variant.NO_OWNER;
            var tips=active.get("neutral").stream().filter(id->rig.children().get(id).isEmpty()
                && (!ownership || owners.contains(id))).sorted().toList();
            for (int i=0;i<tips.size();i++) for (int j=0;j<i;j++) {
                String a=tips.get(i),b=tips.get(j);
                String left=chain(a,moving,ownership,v!=Variant.UNGUARDED),right=chain(b,moving,ownership,v!=Variant.UNGUARDED);
                if (left==null || right==null || parent(left).equals(parent(right))) continue;
                var p=peak(idle.get(a),idle.get(b),v!=Variant.SPEED,v==Variant.SYNC?0:8);
                if (v==Variant.PHASE && Boolean.getBoolean("efpi.branchControls"))
                    controls(a,b,idle.get(a),idle.get(b));
                if (p.similarity<.80) continue;
                if (v==Variant.PHASE && !host(left).equals(host(right))) {
                    include(distinctHosts,left);
                    include(distinctHosts,right);
                }
                include(masks.get(v),left);
                include(masks.get(v),right);
                if (v==Variant.PHASE) System.out.printf(Locale.ROOT,"PEER %s %s %s lag=%d score=%.4f%n",
                    label,a,b,p.lag,p.similarity);
            }
        }
        // A meshless, unobserved holder whose only moving branch was quarantined
        // must not reintroduce the same branch via the descendant proxy.
        if (Boolean.getBoolean("efpi.ordered"))
            System.out.printf("HOST %s before=%d after=%d%n",label,masks.get(Variant.PHASE).size(),distinctHosts.size());
        var repeated=Set.copyOf(masks.get(Variant.PHASE));
        detected=repeated;
        var order=new ArrayList<>(rig.parentFirst());
        Collections.reverse(order);
        for (var mask:masks.values()) {
            for (String id:order) {
                if (moving.contains(id) || owners.contains(id) || core.contains(id)) continue;
                var children=rig.children().get(id);
                if (children.stream().anyMatch(mask::contains) &&
                    children.stream().allMatch(c->mask.contains(c) || (rig.children().get(c).isEmpty() && !moving.contains(c))))
                    mask.add(id);
            }
        }
        equipment.addAll(masks.get(Variant.VISIBLE));
        equipment.addAll(masks.get(Variant.FAN));
        masks.get(Variant.EQUIPMENT).addAll(equipment);
        masks.get(Variant.COMBINED).addAll(equipment);
        masks.get(Variant.COMBINED).addAll(masks.get(Variant.PHASE));
        masks.get(Variant.HOLD).addAll(masks.get(Variant.COMBINED));
        for (var v:Variant.values()) System.out.println("MASK "+label+" "+v+" "+masks.get(v).size());
        for (var id:rig.parentFirst()) {
            boolean locomotion=active.get("walk").contains(id);
            boolean action=active.getOrDefault("attack",Set.of()).contains(id);
            String role=core.contains(id)?"anchor":repeated.contains(id)?"appendage":
                masks.get(Variant.PHASE).contains(id)?"proxy":
                masks.get(Variant.VISIBLE).contains(id)?"conditional":
                equipment.contains(id)?"attachment":
                locomotion && action?"primary_candidate":moving.contains(id)?"mobile":"unknown";
            System.out.println("ROLE\t"+label+"\t"+id+"\t"+role+"\t"+owners.contains(id));
        }
    }

    private static void controls(String a,String b,Vec3[] x,Vec3[] y) {
        var random=new Random(42);
        int passes=0;
        for (int run=0;run<100;run++) {
            var shuffled=y.clone();
            Collections.shuffle(Arrays.asList(shuffled),random);
            if (peak(x,shuffled,true,8).similarity>=.80) passes++;
        }
        System.out.printf(Locale.ROOT,"CONTROL %s %s sync=%.4f w4=%.4f w8=%.4f shuffled=%d/100%n",
            a,b,peak(x,y,true,0).similarity,peak(x,y,true,4).similarity,peak(x,y,true,8).similarity,passes);
    }

    void vote(WindowConsensus consensus) { consensus.add(detected,moving); }

    private Set<String> withProxies(Set<String> appendages) {
        var result=new TreeSet<>(appendages);
        var reverse=new ArrayList<>(rig.parentFirst());
        Collections.reverse(reverse);
        for (String id:reverse) {
            if (moving.contains(id) || owners.contains(id) || core.contains(id)) continue;
            var children=rig.children().get(id);
            if (children.stream().anyMatch(result::contains) &&
                children.stream().allMatch(c->result.contains(c) || (rig.children().get(c).isEmpty() && !moving.contains(c))))
                result.add(id);
        }
        result.addAll(equipment);
        return result;
    }

    void compare(ModelSnapshot source,ModelSnapshot target,List<SourceRegion> regions,List<TargetPart> parts,
                 Map<String,String> aliases,StructureExperiment.Mode mode,ToDoubleBiFunction<String,String> base,
                 Map<String,String> reference,Map<String,List<MatchPair>> result,WindowConsensus consensus) {
        if (Boolean.getBoolean("efpi.ordered")) {
            var kinds=new ArrayList<>(List.of("ORDER","OWN","PARTIAL","EXPAND"));
            if (consensus!=null) {
                kinds.addAll(List.of("VOTE2","VOTE3","PROTECT"));
                if (Boolean.getBoolean("efpi.joint")) {
                    var options=consensus.hypotheses(2,rig,source.rig());
                    System.out.println("HYPOTHESES "+target.modelId()+" "+mode+" kept="+options.size());
                    // VOTE2 and PROTECT already solve these masks separately below.
                }
            }
            for (String kind:kinds) {
                Set<String> voted=switch (kind) {
                    case "VOTE2" -> consensus.mask(2);
                    case "VOTE3" -> consensus.mask(3);
                    case "PROTECT" -> consensus.guard(2,rig,source.rig());
                    default -> null;
                };
                var blocked=voted==null?masks.get(Variant.COMBINED):withProxies(voted);
                if (voted!=null) System.out.println("CONSENSUS "+target.modelId()+" "+kind+" count="+voted.size());
                var support=OrderedExperiment.supported(target,moving,blocked);
                var pairs=StructureExperiment.solve(source.rig(),rig,regions,parts,aliases,mode,(src,id)->{
                    if (blocked.contains(id)) return 10;
                    double score=base.applyAsDouble(src,id);
                    if (!kind.equals("ORDER")) {
                        if (!support.contains(id)) score+=.18;
                        else if (moving.contains(id)) score-=.08;
                    }
                    return score;
                },!kind.equals("OWN"),kind.equals("EXPAND") || voted!=null);
                String key=mode+"_"+kind;
                long hit=pairs.stream().filter(p->p.targetJoint().equals(reference.get(p.sourceRoot()))).count();
                System.out.printf("ORDER %s %s agreed=%d/%d total=%d%n",target.modelId(),key,hit,reference.size(),pairs.size());
                StructureExperiment.log(target.modelId(),key,pairs,source.rig(),rig,aliases,0);
                result.put(key,pairs);
            }
        }
        for (var variant:Variant.values()) {
            var mask=masks.get(variant);
            // Compare re-optimization with leaving the rejected roles open.
            var pairs=variant==Variant.HOLD ? result.get(mode+"_ALL").stream()
                .filter(p->!mask.contains(p.targetJoint())).toList() : StructureExperiment.solve(source.rig(),rig,regions,parts,aliases,mode,
                (src,id)->base.applyAsDouble(src,id)+(mask.contains(id)?2:0));
            String key=mode+"_"+variant;
            long hit=pairs.stream().filter(p->p.targetJoint().equals(reference.get(p.sourceRoot()))).count();
            System.out.printf("BRANCH %s %s agreed=%d/%d total=%d%n",target.modelId(),key,hit,reference.size(),pairs.size());
            StructureExperiment.log(target.modelId(),key,pairs,source.rig(),rig,aliases,0);
            result.put(key,pairs);
        }
    }
}
