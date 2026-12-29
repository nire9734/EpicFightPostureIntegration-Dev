package dev.nire9734.epicfightposture.integration;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="epicfight_posture_integration",value=Dist.CLIENT)
public final class ClientAssetsEvents {
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        TargetObservation.tick();
        ClientAssetsProbe.tick();
    }
}
