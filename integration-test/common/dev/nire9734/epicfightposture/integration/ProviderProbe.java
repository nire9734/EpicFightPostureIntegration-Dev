package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.registry.RegisteredActionReader;
import dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;
import net.minecraft.resources.ResourceLocation;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import yesman.epicfight.api.animation.AnimationManager;

/** Read-only original-armature CE contract witness. Not an execution resolver or reuse authorization. */
final class ProviderProbe {
    static void run(RegisteredActionReader.PreparationEvidence capture){
        for(var action:java.util.List.of(Action.EXECUTION,Action.ASSASSINATION)){
            for(var choice:capture.index().choices(action)){
                try{
                    var id=ResourceLocation.tryParse(choice.key().id());
                    var type=action==Action.EXECUTION?ExecutionTypeManager.getExecutionType(id):ExecutionTypeManager.getAssassinationType(id);
                    var actor=AnimationManager.byKey(choice.actor().orElseThrow().id());
                    var victim=AnimationManager.byKey(choice.victim().id());
                    if(type==null||type.executionAnimation()!=actor||type.executedAnimation()!=victim)
                        throw new IllegalStateException("pair identity changed");
                    var originalArmature=victim.get().getArmature().get();
                    var death=type.getDeathAnimation(originalArmature);
                    String originalDeath=death==null?"UNKNOWN":(death.registryName()!=null&&AnimationManager.byKey(death.registryName().toString())==death?death.registryName().toString():"UNRESOLVED");
                    System.out.println("[EFPI-INTEGRATION] PROVIDER "+action+" "+choice.key().id()+" pairIdentity=true timing="+choice.timing()
                        +" originalDeath="+originalDeath+" targetDeath=UNKNOWN selection=UNKNOWN reuse=UNKNOWN events=UNKNOWN");
                }catch(RuntimeException|LinkageError e){
                    System.out.println("[EFPI-INTEGRATION] PROVIDER "+action+" "+choice.key().id()+" PENDING "+e.getClass().getSimpleName()+": "+e.getMessage());
                }
            }
        }
    }
}
