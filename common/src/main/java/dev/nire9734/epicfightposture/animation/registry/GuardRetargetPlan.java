package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;

/** Runtime conversion for reviewed native guard and paired victim assets. No gameplay or registered
 * animation mutation. Only a missing terminal head helper may be projected out;
 * never drop a limb, guess aliases or synthesize target animation tracks. */
final class GuardRetargetPlan {
    record Prepared(PoseRetargeter.Result converted, SkeletonMatcher.Match match) {}
    static Prepared prepare(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip){
        return prepare(source,target,clip,false,null);
    }
    static Prepared preparePaired(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip){
        return prepare(source,target,clip,true,null);
    }
    static Prepared prepare(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip,
                            java.util.function.Consumer<String> diagnostic){
        return prepare(source,target,clip,false,diagnostic);
    }
    private static Prepared fail(java.util.function.Consumer<String> diagnostic,String reason){
        if(diagnostic!=null)diagnostic.accept(reason);
        return null;
    }
    private static Prepared prepare(SkeletonProfile source,SkeletonProfile target,PoseRetargeter.Clip clip,boolean paired,
                                    java.util.function.Consumer<String> diagnostic){
        if(source==null||target==null||clip==null||!source.fingerprint().equals(clip.skeleton())
                ||clip.seconds()>20||clip.tracks().values().stream().mapToLong(List::size).sum()>GuardBreakVisualPlan.keyBudget(paired))
            return fail(diagnostic,"INPUT_OR_KEY_BUDGET");
        var from=new HashMap<String,SkeletonProfile.Bone>();
        var to=new HashMap<String,SkeletonProfile.Bone>();
        source.bones().forEach(b->from.put(b.name(),b));
        target.bones().forEach(b->to.put(b.name(),b));
        if(!from.keySet().containsAll(clip.tracks().keySet())||!clip.tracks().containsKey("Root"))return fail(diagnostic,"TRACK_NAMES_OR_ROOT");
        // Require the shared named hierarchy. Only a terminal Head_Top helper
        // is known not to be a limb or a link between two mapped joints.
        for(var b:source.bones()){
            var other=to.get(b.name());
            if(other==null){
                if(paired||!headHelper(b,source))return fail(diagnostic,"MISSING_SOURCE_JOINT:"+b.name());
            }else if(!Objects.equals(b.parent(),other.parent()))return fail(diagnostic,"PARENT_MISMATCH:"+b.name());
        }
        for(var b:target.bones())if(!from.containsKey(b.name())&&!headHelper(b,target))return fail(diagnostic,"UNMAPPED_TARGET_JOINT:"+b.name());
        // The actor and CE coordinates are not retargeted. A different root basis
        // would make the native root track an unsafe reference for the pair.
        if(paired){
            var a=from.get("Root");var b=to.get("Root");
            if(a==null||b==null||a.parent()!=null||b.parent()!=null)return null;
            for(int i=0;i<12;i++)if(Math.abs(a.bindLocal().get(i)-b.bindLocal().get(i))>1e-4)return null;
        }
        var retained=new ArrayList<SkeletonProfile.Bone>();
        for(var b:source.bones())if(to.containsKey(b.name()))
            retained.add(new SkeletonProfile.Bone(retained.size(),b.name(),b.parent(),b.bindLocal()));
        var projected=SkeletonProfile.of(retained);
        var tracks=new TreeMap<>(clip.tracks());
        tracks.keySet().retainAll(to.keySet());
        var match=SkeletonMatcher.compare(SkeletonFeatures.of(projected),SkeletonFeatures.of(target));
        if(!match.fullSourceMapping()||match.geometryReviewRequired()||match.scaleEstimate()<.5
                ||match.scaleEstimate()>2||match.maxRelativeSegmentStretch()>2)return fail(diagnostic,diagnostic==null?null:"GEOMETRY mapping="+match.fullSourceMapping()+" review="+match.geometryReviewRequired()+" scale="+match.scaleEstimate()+" stretch="+match.maxRelativeSegmentStretch());
        var plan=RetargetPlan.prepare(projected,target);
        if(!plan.ready()||plan.plan().bindings().values().stream().anyMatch(RetargetPlan.JointBinding::semanticReviewRequired))
            return fail(diagnostic,"BIND_PLAN_REJECTED");
        var converted=PoseRetargeter.convert(plan.plan(),new PoseRetargeter.Clip(projected.fingerprint(),clip.seconds(),tracks));
        if(!converted.previewReady()||converted.reviews().contains(PoseRetargeter.Review.APPROXIMATE_SCALE)
                ||converted.reviews().contains(PoseRetargeter.Review.SEMANTIC_CORRESPONDENCE))return fail(diagnostic,"CONVERSION_REJECTED");
        if(paired){
            // Keep the exact native Root in the actual raw pose (including
            // interpolation). Bound the aggregate LOCAL translation correction
            // as on the existing paired translation path. Rotations and scale
            // still use the verified bind-space conversion.
            var limited=limitPairedTranslations(clip,converted);
            if(limited==null)return null;
            converted=limited;
        }
        return new Prepared(converted,match);
    }
    private static PoseRetargeter.Result limitPairedTranslations(PoseRetargeter.Clip input,PoseRetargeter.Result converted){
        double total=0;
        for(var entry:converted.clip().tracks().entrySet()){
            if(entry.getKey().equals("Root"))continue;
            var original=input.tracks().get(entry.getKey());
            var keys=entry.getValue();
            if(original==null||original.size()!=keys.size())return null;
            double maximum=0;
            for(int i=0;i<keys.size();i++){
                var a=original.get(i);var b=keys.get(i);
                if(Float.compare(a.time(),b.time())!=0)return null;
                var p=a.translation();var q=b.translation();
                maximum=Math.max(maximum,Math.hypot(Math.hypot((double)q.x()-p.x(),(double)q.y()-p.y()),(double)q.z()-p.z()));
            }
            total+=maximum;
        }
        if(!Double.isFinite(total))return null;
        double factor=total>GuardBreakVisualPlan.PAIRED_TOTAL_DELTA?GuardBreakVisualPlan.PAIRED_TOTAL_DELTA/total:1;
        var output=new TreeMap<String,List<PoseRetargeter.Key>>();
        for(var entry:converted.clip().tracks().entrySet()){
            if(entry.getKey().equals("Root"))continue;
            var original=input.tracks().get(entry.getKey());
            var keys=new ArrayList<PoseRetargeter.Key>();
            for(int i=0;i<entry.getValue().size();i++){
                var a=original.get(i);var b=entry.getValue().get(i);
                var p=a.translation();var q=b.translation();
                var t=new SkeletonVec3((float)(p.x()+((double)q.x()-p.x())*factor),
                        (float)(p.y()+((double)q.y()-p.y())*factor),
                        (float)(p.z()+((double)q.z()-p.z())*factor));
                keys.add(new PoseRetargeter.Key(b.time(),t,b.rotation(),b.scale()));
            }
            output.put(entry.getKey(),keys);
        }
        if(output.isEmpty())return null;
        return new PoseRetargeter.Result(converted.status(),new PoseRetargeter.Clip(
                converted.clip().skeleton(),converted.clip().seconds(),output),converted.reviews(),
                "paired victim bind conversion; native root retained");
    }
    private static boolean headHelper(SkeletonProfile.Bone b,SkeletonProfile rig){
        return b.name().equals("Head_Top")&&"Head".equals(b.parent())
                &&rig.bones().stream().noneMatch(child->b.name().equals(child.parent()));
    }
    private GuardRetargetPlan(){}
}
