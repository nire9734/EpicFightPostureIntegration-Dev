package dev.nire9734.epicfightposture.integration;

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
}
