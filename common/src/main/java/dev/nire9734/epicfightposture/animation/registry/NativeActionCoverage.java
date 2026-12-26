package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action;

/**
 * Conservative admission for the already-supported native auto-humanoid path.
 * No new asset assignment, provider callbacks, playback, or terrain decisions.
 * A compatible registered native pair is not a full physical playback proof.
 */
final class NativeActionCoverage {
    record Clip(String id, SkeletonProfile rig, Set<String> tracks) {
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
            var best=available.stream().filter(c->compatible(c.victim(),target)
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
        if(target==null)return legacyGuard;
        var features=SkeletonFeatures.of(target);
        Candidate best=null;
        double bestScore=-1;
        for(var candidate:candidates){
            if(candidate.action()!=Action.GUARD_BREAK||!compatible(candidate.victim(),target))continue;
            var source=candidate.victim().rig();
            var match=SkeletonMatcher.compare(SkeletonFeatures.of(source),features);
            boolean legacy=candidate.victim().id().equals(legacyGuard);
            boolean exact=source.fingerprint().equals(target.fingerprint());
            if(!legacy&&!exact&&(match.geometryReviewRequired()||match.scaleEstimate()<.5
                    ||match.scaleEstimate()>2||match.maxRelativeSegmentStretch()>2))continue;
            double score=exact?2:match.geometryReviewRequired()?0:
                    match.score()/(1+Math.abs(Math.log(match.scaleEstimate())));
            if(!Double.isFinite(score))continue;
            if(best==null||score>bestScore+1e-9||Math.abs(score-bestScore)<=1e-9
                    &&(legacy&&!best.victim().id().equals(legacyGuard)
                    ||!legacy&&!best.victim().id().equals(legacyGuard)&&candidate.id().compareTo(best.id())<0)){
                best=candidate;bestScore=score;
            }
        }
        return best==null?legacyGuard:best.victim().id();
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
