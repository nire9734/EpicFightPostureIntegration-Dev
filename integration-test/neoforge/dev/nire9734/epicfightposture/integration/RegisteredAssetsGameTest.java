package dev.nire9734.epicfightposture.integration;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.network.EpicFightServerBoundPayloadHandler;
import yesman.epicfight.network.client.CPModifyEntityModelYRot;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("epicfight_posture_integration")
@PrefixGameTestTemplate(false)
public final class RegisteredAssetsGameTest {
    @GameTest(template="efpi_integration_empty", timeoutTicks=200)
    public static void registeredAssets(GameTestHelper helper) {
        RegisteredAssetsProbe.run(helper);
    }
    // Force the actual transformed EF target to load, independent of the registry test.
    // Required HEAD injection is enforced by Mixin. No real packet or execution task
    // is sent: the detached null-patch handler invocation proves only the pass gate.
    @GameTest(template="efpi_integration_empty", timeoutTicks=200)
    public static void startupYawMixin(GameTestHelper helper) {
        try {
            var target = EpicFightServerBoundPayloadHandler.class;
            if (!target.isInterface()) throw new IllegalStateException("expected EF interface");
            var lambda = target.getDeclaredMethod("lambda$handleModifyPlayerModelYRot$6",
                    CPModifyEntityModelYRot.class, ServerPlayerPatch.class);
            if (!Modifier.isStatic(lambda.getModifiers()) || !lambda.isSynthetic())
                throw new IllegalStateException("unexpected EF callback contract");
            var handlers = Arrays.stream(target.getDeclaredMethods())
                    .filter(method -> method.getName().contains("efpi$rejectStaleStartupYaw"))
                    .filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[]{
                            CPModifyEntityModelYRot.class, ServerPlayerPatch.class, CallbackInfo.class}))
                    .toList();
            if (handlers.size() != 1 || !Modifier.isStatic(handlers.get(0).getModifiers()))
                throw new IllegalStateException("required transformed EFPI handler missing");
            var handler = handlers.get(0);
            handler.setAccessible(true);
            for (boolean disable : new boolean[]{false, true}) {
                var callback = new CallbackInfo("yaw", true);
                handler.invoke(null, new CPModifyEntityModelYRot(90F, disable), null, callback);
                if (callback.isCancelled()) throw new IllegalStateException("null patch rejected");
            }
            System.out.println("[EFPI-INTEGRATION] YAW transformed=OBSERVED requiredInjection=1 nullPatchPass=2 realPacket=UNTESTED");
            helper.succeed();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("transformed yaw handler audit failed", e);
        }
    }
}
