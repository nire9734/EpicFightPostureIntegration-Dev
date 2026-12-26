package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action;

/**
 * Conservative admission for the already-supported native auto-humanoid path.
 * No new asset assignment, provider callbacks, playback, or terrain decisions.
 * A compatible registered native pair is not a full physical playback proof.
 */
final class NativeActionCoverage {
    record Clip(String id, SkeletonProfile rig, Set<String> tracks, PoseRetargeter.Clip channels,boolean reviewedPair) {
        Clip(String id,SkeletonProfile rig,Set<String> tracks){this(id,rig,tracks,null,false);}
        Clip(String id,SkeletonProfile rig,Set<String> tracks,PoseRetargeter.Clip channels){this(id,rig,tracks,channels,false);}
        Clip { tracks = Set.copyOf(tracks); }
    }
    record Candidate(Action action, String id, Clip actor, Clip victim) {
        Candidate {
            Objects.requireNonNull(action);
            Objects.requireNonNull(id);
            Objects.requireNonNull(victim);
            if ((action == Action.GUARD_BREAK) != (actor == null))
                throw new IllegalArgumentException("pair role mismatch");
        }
    }
    enum Failure { NO_REGISTERED_ASSET, INCOMPATIBLE_BIND }
    record Decision(Map<Action,String> selected, Map<Action,Failure> missing) {
        Decision { selected=Map.copyOf(selected); missing=Map.copyOf(missing); }
        boolean supported(){return missing.isEmpty() && selected.size()==Action.values().length;}
    }

    static Decision evaluate(SkeletonProfile target, SkeletonProfile actorRig, String guard,
                             List<Candidate> candidates) {
        var selected=new EnumMap<Action,String>(Action.class);
        var missing=new EnumMap<Action,Failure>(Action.class);
        for(var action:Action.values()){
            var available=candidates.stream().filter(c->c.action()==action)
                    .filter(c->action!=Action.GUARD_BREAK || c.victim().id().equals(guard)).toList();
            var best=available.stream().filter(c->(action==Action.GUARD_BREAK?guardCompatible(c.victim(),target):pairCompatible(c.victim(),target))
                            && (c.actor()==null || compatible(c.actor(),actorRig)))
                    .min(Comparator.<Candidate>comparingInt(c->c.victim().rig().fingerprint()
                            .equals(target.fingerprint())?0:1).thenComparing(Candidate::id));
            if(best.isPresent())selected.put(action,best.get().id());
            else missing.put(action,available.isEmpty()?Failure.NO_REGISTERED_ASSET:Failure.INCOMPATIBLE_BIND);
        }
        return new Decision(selected,missing);
    }

    /** Rank only already reviewed guard resources; keep the legacy guard on ties
     * or when a new source requires more than the current visual contract. */
    static String selectGuard(SkeletonProfile target,String legacyGuard,List<Candidate> candidates){
        return selectGuard(target,legacyGuard,candidates,null);
    }
    static String selectGuard(SkeletonProfile target,String legacyGuard,List<Candidate> candidates,
                              java.util.function.BiConsumer<String,String> diagnostic){
        if(target==null)return legacyGuard;
        var features=SkeletonFeatures.of(target);
        Candidate best=null;
        double bestScore=-1;
        for(var candidate:candidates){
            if(candidate.action()!=Action.GUARD_BREAK)continue;
            var source=candidate.victim().rig();
            SkeletonMatcher.Match match;
            if(compatible(candidate.victim(),target))match=SkeletonMatcher.compare(SkeletonFeatures.of(source),features);
            else {
                var clip=candidate.victim();
                var converted=guardConversion(clip,target,diagnostic==null?null:reason->diagnostic.accept(clip.id(),reason));
                if(converted==null)continue;
                match=converted.match();
            }
            boolean legacy=candidate.victim().id().equals(legacyGuard);
            boolean exact=source.fingerprint().equals(target.fingerprint());
            if(!legacy&&!exact&&(match.geometryReviewRequired()||match.scaleEstimate()<.5
                    ||match.scaleEstimate()>2||match.maxRelativeSegmentStretch()>2)){
                if(diagnostic!=null)diagnostic.accept(candidate.victim().id(),"RANK_GEOMETRY review="+match.geometryReviewRequired()
                        +" scale="+match.scaleEstimate()+" stretch="+match.maxRelativeSegmentStretch());
                continue;
            }
            double score=exact?2:match.geometryReviewRequired()?0:
                    match.score()/(1+Math.abs(Math.log(match.scaleEstimate())));
            if(diagnostic!=null)diagnostic.accept(candidate.victim().id(),"RANK score="+score+" exact="+exact
                    +" scale="+match.scaleEstimate()+" stretch="+match.maxRelativeSegmentStretch());
            if(!Double.isFinite(score))continue;
            if(best==null||score>bestScore+1e-9||Math.abs(score-bestScore)<=1e-9
                    &&(legacy&&!best.victim().id().equals(legacyGuard)
                    ||!legacy&&!best.victim().id().equals(legacyGuard)&&candidate.id().compareTo(best.id())<0)){
                best=candidate;bestScore=score;
            }
        }
        return best==null?legacyGuard:best.victim().id();
    }

    static GuardRetargetPlan.Prepared guardConversion(Clip clip,SkeletonProfile target){
        return guardConversion(clip,target,null);
    }
    private static GuardRetargetPlan.Prepared guardConversion(Clip clip,SkeletonProfile target,java.util.function.Consumer<String> diagnostic){
        if(clip==null||clip.channels()==null||!clip.tracks().equals(clip.channels().tracks().keySet())){
            if(diagnostic!=null)diagnostic.accept("CHANNELS_UNAVAILABLE");
            return null;
        }
        return GuardRetargetPlan.prepare(clip.rig(),target,clip.channels(),diagnostic);
    }
    static boolean guardCompatible(Clip clip,SkeletonProfile target){
        return compatible(clip,target)||guardConversion(clip,target)!=null;
    }
    static boolean legacyPairCompatible(Action action,SkeletonProfile target,SkeletonProfile actorRig,List<Candidate> candidates){
        return candidates.stream().anyMatch(c->c.action()==action&&c.actor()!=null
                &&compatible(c.victim(),target)&&compatible(c.actor(),actorRig));
    }
    static boolean allowsExtendedPair(Action action,Candidate candidate,SkeletonProfile target,SkeletonProfile actorRig){
        return candidate!=null&&candidate.action()==action&&candidate.actor()!=null&&candidate.victim().reviewedPair()
                &&compatible(candidate.actor(),actorRig)&&pairCompatible(candidate.victim(),target);
    }
    static boolean pairCompatible(Clip clip,SkeletonProfile target){
        if(compatible(clip,target))return true;
        return clip!=null&&clip.reviewedPair()&&clip.channels()!=null
                &&clip.tracks().equals(clip.channels().tracks().keySet())
                &&GuardRetargetPlan.preparePaired(clip.rig(),target,clip.channels())!=null;
    }
    static boolean compatible(Clip clip,SkeletonProfile target){
        if(clip==null||target==null||clip.rig()==null||clip.tracks().isEmpty())return false;
        var source=clip.rig();
        if(source.fingerprint().equals(target.fingerprint())){
            // Exact authored bind does not require a visual conversion basis.
            if(!SkeletonFeatures.of(source).geometryValid())return false;
        }else if(GuardBreakVisualPlan.structureIssue(source,target)!=null)return false;
        var sourceNames=new HashSet<String>();
        for(var bone:source.bones())sourceNames.add(bone.name());
        // structureIssue already establishes the source names on the target.
        return sourceNames.containsAll(clip.tracks());
    }
    private NativeActionCoverage(){}
}
