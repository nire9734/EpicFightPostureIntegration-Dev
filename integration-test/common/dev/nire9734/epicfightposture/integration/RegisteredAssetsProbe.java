package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.registry.RuntimeAnimationRegistry;
import net.minecraft.gametest.framework.GameTestHelper;
import java.util.List;
import java.util.regex.Pattern;

/** Only included in opt-in GameTest runs. Uses the production read-only audit on the server thread. */
public final class RegisteredAssetsProbe {
    private RegisteredAssetsProbe() {}
    private static final String PREFIX="[EFPI-INTEGRATION] ";
    private static void log(String line) { System.out.println(PREFIX+line); }
    private static int count(String line,String field) {
        var match=Pattern.compile("(?:^| )"+Pattern.quote(field)+"=([0-9]+)(?: |$)").matcher(line);
        return match.find()?Integer.parseInt(match.group(1)):-1;
    }
    private static String row(List<String> lines,String action) {
        return lines.stream().filter(s->s.startsWith(action+" resolved=")).findFirst().orElse("");
    }
    public static void run(GameTestHelper helper) {
        var server=helper.getLevel().getServer();
        if(!server.isSameThread()) throw new IllegalStateException("not on the owning server thread");
        log("LIFECYCLE reached=GAMETEST server="+server.getClass().getName());
        var lines=RuntimeAnimationRegistry.auditPrepublication();
        for(String line:lines) log("AUDIT "+line);
        String summary=lines.isEmpty()?"":lines.get(0);
        int assets=count(summary,"assets");
        String nativeSources=lines.stream().filter(x->x.startsWith("PREPUBLICATION nativeSources=")).findFirst().orElse("");
        int sources=count(nativeSources,"nativeSources");
        boolean ready=assets>0;
        boolean allResolved=true;
        boolean allRaw=true;
        for(String action:List.of("GUARD_BREAK","EXECUTION","ASSASSINATION")) {
            String row=row(lines,action);
            allResolved &= count(row,"resolved")>0;
            allRaw &= count(row,"rawParticipants")>0;
        }
        log("RESULT registry="+(ready?"OBSERVED":"UNAVAILABLE")+" efAssets="+assets+" nativeSources="+sources
                +" allThreeResolved="+allResolved+" allThreeRaw="+allRaw
                +" canonical=UNPROVEN silverfish=PENDING providerScope=UNKNOWN publication=NOT_AUTHORIZED");
        if(!ready || !allResolved || !allRaw || sources<=0)
            throw new IllegalStateException("EFPI registered asset audit incomplete; see EFPI-INTEGRATION result");
        // Detached real entity construction on the server thread; no spawn, AI tick,
        // equipment, task, renderer or registration mutation.
        var illusioner=net.minecraft.world.entity.EntityType.ILLUSIONER.create(helper.getLevel());
        if(illusioner==null)log("OWNER_ENTITY minecraft:illusioner construction=UNAVAILABLE");
        else {
            var attached=yesman.epicfight.world.capabilities.EpicFightCapabilities.getEntityPatch(
                illusioner,yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch.class);
            log("OWNER_ENTITY minecraft:illusioner constructed=true addedToWorld=false attached="+
                (attached==null?"NONE":attached.getClass().getName())+" serverAuthority=UNPROVEN");
        }
        RawChannelProbe.run();
        log("PASS registered-assets raw evidence only");
        helper.succeed();
    }
}
