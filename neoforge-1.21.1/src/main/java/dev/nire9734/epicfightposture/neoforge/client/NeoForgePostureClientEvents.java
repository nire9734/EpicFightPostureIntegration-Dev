package dev.nire9734.epicfightposture.neoforge.client;

import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import net.neoforged.neoforge.event.level.LevelEvent;
import dev.nire9734.epicfightposture.client.ServerVersionNotice;
import dev.nire9734.epicfightposture.neoforge.network.NeoForgeServerVersionPayload;
import dev.nire9734.epicfightposture.compat.humanoid.client.GenericLiveObservation;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.neoforge.compat.models.NeoForgeSourceModelPreparation;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import dev.nire9734.epicfightposture.neoforge.compat.NeoForgeAutoCompatibility;
import dev.nire9734.epicfightposture.neoforge.NeoForgeServerSettings;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Prevent stale UUID/entity-id entries when switching worlds or servers. */
@EventBusSubscriber(modid = "epicfight_posture_integration", value = Dist.CLIENT)
public final class NeoForgePostureClientEvents {
    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        NeoForgeAutoCompatibility.recoverClientRegistrationsOnWorldJoin();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        GenericLiveObservation.clear();
        ClientPostureStore.clear();
        dev.nire9734.epicfightposture.client.ClientSpecialPlaybackDiagnostics.clear();
        ClientExecutionProtection.clear();
        NeoForgeServerSettings.clearRemoteSnapshot();
        ServerVersionNotice.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            GenericLiveObservation.clear();
            ClientExecutionProtection.clear();
            dev.nire9734.epicfightposture.client.ClientSpecialPlaybackDiagnostics.clear();
        }
    }

    /** Shows the one-line version notice once the chat is available after login. */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        sampleGenericLive();
        if (!ServerVersionNotice.hasPending()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        String local = NeoForgeServerVersionPayload.localModVersion();
        String server = ServerVersionNotice.takeMismatch(local);
        if (server != null) {
            minecraft.gui.getChat().addMessage(Component.translatable(
                    ServerVersionNotice.TRANSLATION_KEY, server, local).withStyle(ChatFormatting.YELLOW));
        }
    }

    private static final org.slf4j.Logger GENERIC_LOGGER=LogUtils.getLogger();
    private static void sampleGenericLive() {
        if(!GenericLiveObservation.enabled())return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.level.getGameTime()%20!=0)return;
        int count=0;
        for(LivingEntity entity:mc.level.getEntitiesOfClass(LivingEntity.class,mc.player.getBoundingBox().inflate(16))) {
            if(entity==mc.player)continue;
            if(count++>=32)break;
            var id=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            if(id==null)continue;
            GenericLiveObservation.observe(entity,id.toString(),NeoForgeAutoCompatibility.genericCaptureOwner(entity.getType()),
                    ()->mc.getEntityRenderDispatcher().getRenderer(entity),
                    (renderer,g)->NeoForgeSourceModelPreparation.captureForDiscovery(renderer,id.toString(),g),
                    GENERIC_LOGGER);
        }
    }
    private NeoForgePostureClientEvents() {}
}


