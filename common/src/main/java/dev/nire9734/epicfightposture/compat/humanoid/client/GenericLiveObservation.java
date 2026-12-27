package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import org.slf4j.Logger;
import java.util.*;
import java.util.function.Supplier;
import java.util.function.BiFunction;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;

/** Bounded opt-in observation of real entities and their already attached EF patch.
 * Does not attach a patch, replace armatures, or certify live model variants. */
public final class GenericLiveObservation {
    private static final int LIMIT=128;
    private static final Set<String> seen=new HashSet<>();
    private static long generation=-1;
    private GenericLiveObservation(){}
    public static synchronized void clear(){seen.clear();generation=-1;}
    public static boolean enabled(){return Boolean.getBoolean("efpi.runtimeDiagnostics");}
    public static synchronized void observe(LivingEntity entity,String id,GenericArmatureAdapter.Owner owner,
                                            Supplier<EntityRenderer<?>> rendererSource,
                                            BiFunction<EntityRenderer<?>,Long,ModelSnapshot> capture,Logger logger){
        if(!enabled())return;
        long gen=GenericModelPreparation.generation();
        if(gen!=generation){seen.clear();generation=gen;}
        if(seen.size()>=LIMIT||!seen.add(id))return;
        String model="PENDING",nativeRig="PENDING",patchType="none",detail="";
        String rendererType="unknown",modelType="unknown",staticMatch="UNKNOWN";
        try {
            var renderer=Objects.requireNonNull(rendererSource.get());
            rendererType=renderer.getClass().getName();
            if(renderer instanceof LivingEntityRenderer<?,?> living&&living.getModel()!=null)
                modelType=living.getModel().getClass().getName();
            var snapshot=capture.apply(renderer,gen);
            if(snapshot.generation()!=gen||!snapshot.modelId().equals(id))throw new IllegalArgumentException("live capture identity");
            var fp=SnapshotFingerprint.of(snapshot);
            var entry=GenericModelPreparation.entries().get(id);
            if(entry!=null&&entry.generation()==gen&&entry.fingerprint().isPresent())
                staticMatch=entry.fingerprint().orElseThrow().equals(fp)?"SAME_STATIC_CAPTURE":"DIFFERENT_STATIC_CAPTURE";
            model="OBSERVED:"+fp.instance()+":rig="+snapshot.rig().joints().size()+":vertices="+
                    snapshot.mesh().value().map(m->m.vertices().size()).orElse(0);
        }catch(RuntimeException|LinkageError|StackOverflowError e){detail=" model="+e.getClass().getSimpleName()+":"+e.getMessage();}
        try {
            LivingEntityPatch<?> patch=EpicFightCapabilities.getEntityPatch(entity,LivingEntityPatch.class);
            if(patch!=null){
                patchType=patch.getClass().getName();
                var snapshot=GenericArmatureAdapter.captureNative(patch.getArmature(),id,gen);
                nativeRig="OBSERVED:"+SnapshotFingerprint.of(snapshot).rig()+":joints="+snapshot.rig().joints().size();
            }else nativeRig="ABSENT";
        }catch(RuntimeException|LinkageError e){detail+=" native="+e.getClass().getSimpleName()+":"+e.getMessage();}
        logger.info("EFPI I1 LIVE id={} generation={} owner={} renderer={} modelClass={} staticBindModel={} staticMatch={} attachedPatch={} attachedNativeRig={}{}",
                id,gen,owner,rendererType,modelType,model,staticMatch,patchType,nativeRig,detail);
    }
}
