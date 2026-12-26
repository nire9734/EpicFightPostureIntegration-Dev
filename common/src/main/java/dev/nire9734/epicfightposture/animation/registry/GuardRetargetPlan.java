package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Runtime conversion for reviewed native guard assets. No gameplay or registered
 * animation mutation. Only a missing terminal head helper may be projected out;
 * never drop a limb, guess aliases or synthesize target animation tracks. */
final class GuardRetargetPlan {
    record Prepared(PoseRetargeter.Result converted, SkeletonMatcher.Match match) {}
    static Prepared prepare(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip){
        if(source==null||target==null||clip==null||!source.fingerprint().equals(clip.skeleton())
                ||clip.seconds()>20||clip.tracks().values().stream().mapToLong(List::size).sum()>GuardBreakVisualPlan.MAX_KEYS)
            return null;
        var from=new HashMap<String,SkeletonProfile.Bone>();
        var to=new HashMap<String,SkeletonProfile.Bone>();
        source.bones().forEach(b->from.put(b.name(),b));
        target.bones().forEach(b->to.put(b.name(),b));
        if(!from.keySet().containsAll(clip.tracks().keySet())||!clip.tracks().containsKey("Root"))return null;
        // Require the shared named hierarchy. Only a terminal Head_Top helper
        // is known not to be a limb or a link between two mapped joints.
        for(var b:source.bones()){
            var other=to.get(b.name());
            if(other==null){
                if(!headHelper(b,source))return null;
            }else if(!Objects.equals(b.parent(),other.parent()))return null;
        }
        for(var b:target.bones())if(!from.containsKey(b.name())&&!headHelper(b,target))return null;
        var retained=new ArrayList<SkeletonProfile.Bone>();
        for(var b:source.bones())if(to.containsKey(b.name()))
            retained.add(new SkeletonProfile.Bone(retained.size(),b.name(),b.parent(),b.bindLocal()));
        var projected=SkeletonProfile.of(retained);
        var tracks=new TreeMap<>(clip.tracks());
        tracks.keySet().retainAll(to.keySet());
        var match=SkeletonMatcher.compare(SkeletonFeatures.of(projected),SkeletonFeatures.of(target));
        if(!match.fullSourceMapping()||match.geometryReviewRequired()||match.scaleEstimate()<.5
                ||match.scaleEstimate()>2||match.maxRelativeSegmentStretch()>2)return null;
        var plan=RetargetPlan.prepare(projected,target);
        if(!plan.ready()||plan.plan().bindings().values().stream().anyMatch(RetargetPlan.JointBinding::semanticReviewRequired))
            return null;
        var converted=PoseRetargeter.convert(plan.plan(),new PoseRetargeter.Clip(projected.fingerprint(),clip.seconds(),tracks));
        if(!converted.previewReady()||converted.reviews().contains(PoseRetargeter.Review.APPROXIMATE_SCALE)
                ||converted.reviews().contains(PoseRetargeter.Review.SEMANTIC_CORRESPONDENCE))return null;
        return new Prepared(converted,match);
    }
    private static boolean headHelper(SkeletonProfile.Bone b,SkeletonProfile rig){
        return b.name().equals("Head_Top")&&"Head".equals(b.parent())
                &&rig.bones().stream().noneMatch(child->b.name().equals(child.parent()));
    }
    private GuardRetargetPlan(){}
}
