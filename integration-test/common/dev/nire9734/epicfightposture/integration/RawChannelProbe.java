package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.registry.*;
import dev.nire9734.epicfightposture.animation.core.*;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.asset.JsonAssetLoader;
import java.util.*;

/** Test-only comparison of already registered server channels and the same
 * resource decoded into an independent armature. No registration or playback. */
final class RawChannelProbe {
    private RawChannelProbe(){}
    private static void log(String value){System.out.println("[EFPI-INTEGRATION] "+value);}
    static void run(){
        long generation=RuntimeAnimationRegistry.snapshot().generation();
        runCaptured(RegisteredActionReader.capturePreparationEvidence(generation), false);
    }
    static void runCaptured(RegisteredActionReader.PreparationEvidence capture,boolean client){
        long generation=capture.index().generation();
        ProviderProbe.run(capture);
        int inspected=0, resourceAvailable=0, runtimeCanonical=0, resourceCanonical=0, reduced=0;
        for(var e:capture.sources().entrySet()){
            var k=e.getKey();var source=e.getValue();
            var accessor=AnimationManager.byKey(k.id());var a=accessor.get();
            var arm=a.getArmature().get();var raw=a.getAnimationClip();
            var before=RegisteredActionReader.inspectNativeSource(k,generation,arm,raw);
            if(!before.rawRig().equals(source.rawRig())||!before.rawClip().equals(source.rawClip()))
                throw new IllegalStateException("generation or raw clip changed "+k.id());
            inspected++;
            try{
                var map=new TreeMap<String,String>();
                for(var joint:source.model().rig().joints())
                    if(map.put(joint.name(),joint.id())!=null)throw new IllegalStateException("duplicate native joint name");
                var conversion=EpicFightCoreClipReader.inspectRawChannels(source.model(),arm.rootJoint,map,k.stable(),raw);
                if(conversion.clip().filter(c->c.supported()).isPresent())throw new IllegalStateException("unexpected runtime certification");
                if(conversion.clip().isPresent())runtimeCanonical++;
                // loadAnimationClip(Armature) reads the same registered resource but does not run
                // loadClipForAnimation(StaticAnimation)'s dedicated-side track filter or add properties.
                var copy=arm.deepCopy();
                if(copy==arm||copy.rootJoint==arm.rootJoint)
                    throw new IllegalArgumentException("armature not detached");
                var detached=new JsonAssetLoader(AnimationManager.getAnimationResourceManager(),a.getLocation()).loadAnimationClip(copy);
                if(TemporalProbe.hasNonIncreasing(detached)){
                    // A second independent decode: never normalize or mutate the source used by the raw audit.
                    var timeCopy=new JsonAssetLoader(AnimationManager.getAnimationResourceManager(),a.getLocation()).loadAnimationClip(arm.deepCopy());
                    TemporalProbe.run(k.id(),raw,timeCopy,source.rawRig());
                }
                var full=RegisteredActionReader.inspectNativeSource(k,generation,copy,detached);
                if(!source.rawRig().equals(full.rawRig()))throw new IllegalArgumentException("detached bind differs");
                resourceAvailable++;
                var registered=EpicFightClipAdapter.inspect(source.rawRig(),raw);
                var loaded=EpicFightClipAdapter.inspect(full.rawRig(),detached);
                boolean subset=loaded.clip().tracks().keySet().containsAll(registered.clip().tracks().keySet());
                long sharedExact=registered.clip().tracks().entrySet().stream()
                    .filter(x->x.getValue().equals(loaded.clip().tracks().get(x.getKey()))).count();
                if(full.tracks()>source.tracks())reduced++;
                var fullConversion=EpicFightCoreClipReader.inspectRawChannels(full.model(),copy.rootJoint,map,k.stable(),detached);
                if(fullConversion.clip().filter(c->c.supported()).isPresent())throw new IllegalStateException("unexpected runtime certification");
                if(fullConversion.clip().isPresent())resourceCanonical++;
                log("CHANNEL "+k.id()+" nativeClass="+a.getClass().getSimpleName()+" "+(client?"clientTracks":"serverTracks")+"="+source.tracks()
                    +" detachedTracks="+full.tracks()+" "+(client?"clientKeys":"serverKeys")+"="+source.keys()+" detachedKeys="+full.keys()
                    +" subset="+subset+" sharedExact="+sharedExact+" detachedDigest="+full.rawClip()
                    +" "+(client?"clientGeometry":"serverGeometry")+"="+conversion.clip().isPresent()+" detachedGeometry="+fullConversion.clip().isPresent()
                    +" "+(client?"clientReason":"serverReason")+"="+conversion.reason()+" detachedReason="+fullConversion.reason()+" runtimeContract=UNKNOWN");
            }catch(RuntimeException|LinkageError unavailable){
                log("CHANNEL "+k.id()+" PENDING "+unavailable.getClass().getSimpleName()+": "+unavailable.getMessage());
            }finally{
                var after=RegisteredActionReader.inspectNativeSource(k,generation,arm,a.getAnimationClip());
                if(raw!=a.getAnimationClip()||!before.rawRig().equals(after.rawRig())||!before.rawClip().equals(after.rawClip()))
                    throw new IllegalStateException("registered clip or bind mutated "+k.id());
            }
        }
        if(inspected==0||(!client&&generation!=RuntimeAnimationRegistry.snapshot().generation()))
            throw new IllegalStateException("missing or stale channel audit");
        log("CHANNEL_SUMMARY inspected="+inspected+" detached="+resourceAvailable+" reduced="+reduced
            +" serverGeometry="+runtimeCanonical+" detachedGeometry="+resourceCanonical
            +" runtimeCanonical=0 providerScope=UNKNOWN silverfish=PENDING");
    }
}
