package dev.nire9734.epicfightposture.integration;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
@EventBusSubscriber(modid="epicfight_posture_integration",value=Dist.CLIENT)
public final class ClientAssetsEvents {
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        
        ClientAssetsProbe.tick();
    }
}
