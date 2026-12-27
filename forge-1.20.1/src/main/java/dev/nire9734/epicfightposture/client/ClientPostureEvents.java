package dev.nire9734.epicfightposture.client;

import dev.nire9734.epicfightposture.EpicFightPostureIntegration;
import dev.nire9734.epicfightposture.PostureServerConfig;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.network.ServerVersionPacket;
import dev.nire9734.epicfightposture.compat.humanoid.client.GenericLiveObservation;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.client.SourceModelPreparation;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Event-driven cleanup for client posture and synchronized server-policy caches. */
@Mod.EventBusSubscriber(
        modid = EpicFightPostureIntegration.MODID,
        bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT
)
public final class ClientPostureEvents {
    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        ClientPostureStore.remove(entity.getId(), entity.getUUID());
        ClientExecutionProtection.remove(entity.getId(), entity.getUUID());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            GenericLiveObservation.clear();
            ClientPostureStore.clear();
            dev.nire9734.epicfightposture.client.ClientSpecialPlaybackDiagnostics.clear();
            ClientExecutionProtection.clear();
        }
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        VanillaHumanoidCompat.recoverClientRegistrationsOnWorldJoin();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        GenericLiveObservation.clear();
        ClientPostureStore.clear();
        dev.nire9734.epicfightposture.client.ClientSpecialPlaybackDiagnostics.clear();
        ClientExecutionProtection.clear();
        PostureServerConfig.clearRemoteSnapshot();
        ServerVersionNotice.clear();
    }

    /** Shows the one-line version notice once the chat is available after login. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        sampleGenericLive();
        if (!ServerVersionNotice.hasPending()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        String local = ServerVersionPacket.localModVersion();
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
            var id=net.minecraft.world.entity.EntityType.getKey(entity.getType());
            if(id==null)continue;
            GenericLiveObservation.observe(entity,id.toString(),VanillaHumanoidCompat.genericCaptureOwner(entity.getType()),
                    ()->mc.getEntityRenderDispatcher().getRenderer(entity),
                    (renderer,g)->SourceModelPreparation.captureForDiscovery(renderer,id.toString(),g),
                    GENERIC_LOGGER);
        }
    }
    private ClientPostureEvents() {
    }
}


