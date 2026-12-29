package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.core.BodyRegionMatcher.*;
import java.util.*;

/** Maximum savings over omission on a partial, ancestry-preserving tree embedding. */
final class OrderedExperiment {
    private record Plan(double gain, List<MatchPair> pairs) {}
    private record Key(String a,String b) {}
    private final Rig source,target;
    private final boolean promote;
    private final Map<Key,Plan> memo=new HashMap<>();
    private final Map<Key,Plan> direct=new HashMap<>();

    OrderedExperiment(Rig source,Rig target,boolean promote) {
        this.promote=promote;
        this.source=source;
        this.target=target;
    }

    List<MatchPair> solve(List<SourceRegion> regions,List<TargetPart> nodes,List<TargetPart> proxy,
                          double[][] cost,double omit) {
        for (int i=0;i<regions.size();i++) for (int j=0;j<nodes.size();j++) {
            var s=regions.get(i);
            var t=proxy.get(j);
            if (cost[i][j]>=omit) continue;
            String id=nodes.get(j).jointId();
            var pair=new MatchPair(s.rootJoint(),s.distalJoint(),id,cost[i][j],
                s.normCenter().subtract(t.normCenter()).length(),s.normSize().subtract(t.normSize()).length(),
                s.normCenter().x()*t.normCenter().x()>=0);
            direct.put(new Key(s.rootJoint(),id),new Plan(omit-cost[i][j],List.of(pair)));
        }
        var result=forest(source.roots(),target.roots()).pairs;
        for (var a:result) for (var b:result) if (a!=b) {
            if (a.sourceRoot().equals(b.sourceRoot()) || a.targetJoint().equals(b.targetJoint()) ||
                ancestor(source,a.sourceRoot(),b.sourceRoot())!=ancestor(target,a.targetJoint(),b.targetJoint()))
                throw new IllegalStateException("non-injective or inconsistent branch order");
        }
        return result;
    }

    private static boolean ancestor(Rig rig,String a,String b) {
        for (String p=b;p!=null;p=rig.byId().get(p).parentId().orElse(null))
            if (a.equals(p)) return true;
        return false;
    }

    private Plan forest(List<String> a,List<String> b) {
        if (a.isEmpty() || b.isEmpty()) return new Plan(0,List.of());
        double[][] costs=new double[a.size()][a.size()+b.size()];
        for (int i=0;i<a.size();i++) for (int j=0;j<b.size();j++)
            costs[i][j]=-align(a.get(i),b.get(j)).gain;
        int[] assignment=StructureExperiment.assign(costs);
        var pairs=new ArrayList<MatchPair>();
        double gain=0;
        for (int i=0;i<a.size();i++) if (assignment[i]<b.size()) {
            var plan=align(a.get(i),b.get(assignment[i]));
            pairs.addAll(plan.pairs);
            gain+=plan.gain;
        }
        return new Plan(gain,List.copyOf(pairs));
    }

    // One level of promotion at a branch point; its skipped joint earns no match.
    private Plan expand(Plan best,List<String> small,List<String> large,Rig rig,boolean left) {
        for (String root:small) {
            var children=rig.children().get(root);
            if (children.size()<2 || children.size()>8) continue;
            var promoted=new ArrayList<>(small);
            promoted.remove(root);
            promoted.addAll(children);
            var next=left?forest(promoted,large):forest(large,promoted);
            if (next.gain>best.gain) best=next;
        }
        return best;
    }

    private Plan align(String a,String b) {
        Key key=new Key(a,b);
        Plan cached=memo.get(key);
        if (cached!=null) return cached;
        var left=source.children().get(a);
        var right=target.children().get(b);
        Plan best=forest(left,right);
        if (promote && !left.isEmpty() && !right.isEmpty()) {
            if (left.size()<right.size()) best=expand(best,left,right,source,true);
            if (right.size()<left.size()) best=expand(best,right,left,target,false);
        }
        var root=direct.get(key);
        if (root!=null) {
            var pairs=new ArrayList<>(root.pairs);
            pairs.addAll(best.pairs);
            best=new Plan(root.gain+best.gain,List.copyOf(pairs));
        }
        // Contract one edge; never promote multiple siblings onto one chain.
        for (String id:left) {
            Plan next=align(id,b);
            if (next.gain>best.gain) best=next;
        }
        for (String id:right) {
            Plan next=align(a,id);
            if (next.gain>best.gain) best=next;
        }
        memo.put(key,best);
        return best;
    }

    // Empty pivots are supported by attached faces up to the next observed independent motion.
    static Set<String> supported(ModelSnapshot target,Set<String> moving,Set<String> excluded) {
        var supported=new HashSet<String>();
        for (var face:target.mesh().value().orElseThrow().faces()) {
            String id=face.ownerJoint().value().orElse(null);
            while (id!=null && !excluded.contains(id)) {
                supported.add(id);
                if (moving.contains(id)) break;
                id=target.rig().byId().get(id).parentId().orElse(null);
            }
        }
        return supported;
    }
}
