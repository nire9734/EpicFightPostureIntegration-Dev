package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter;
import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.model.SilverfishModel;
import net.minecraft.world.damagesource.DamageSource;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.gameasset.Animations;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import static org.junit.jupiter.api.Assertions.*;

/** Finite test of real dependency classes and bytecode. No published Patch,
 * no Entity/Level, no claim of real event bus combat equivalence. */
class GenericPatchContractTest {
    private static final String EF = "yesman/epicfight/";
    private static final String PATCH = EF + "world/capabilities/entitypatch/LivingEntityPatch";
    private static final String HURTABLE = EF + "world/capabilities/entitypatch/HurtableEntityPatch";
    private static final String ANIMATOR = EF + "api/animation/Animator";
    private static final String CLIENT = EF + "api/client/animation/ClientAnimator";
    private static final String ARMATURES = EF + "gameasset/Armatures";
    private static final String PROVIDERS = EF + "world/capabilities/provider/";
    private static final String NEO_EVENTS = EF + "api/event/impl/VanillaEntityEventHooks";
    private static final String FORGE_EVENTS = EF + "events/EntityEvents";
    private static final boolean NEO = GenericPatchContractTest.class.getClassLoader().getResource(NEO_EVENTS + ".class") != null;

    private static DetachedGenericPatchFixture fixture(boolean client, boolean passthrough) {
        var model = new SilverfishModel<>(SilverfishModel.createBodyLayer().bakeRoot());
        var source = ModelPartSnapshotAdapter.capture(model, "minecraft:silverfish",
                Evidence.Observation.unknown(new Evidence(Evidence.Origin.UNKNOWN, "test", "no runtime variant evidence")), 1);
        var built = GenericArmatureAdapter.create("efpi:test", source);
        assertEquals(12, built.armature().getJointNumber());
        return new DetachedGenericPatchFixture(built.armature(), client, passthrough);
    }
    private static DamageSource source() {
        // Source-independent finite fixture: no Minecraft registry bootstrap or real damage event.
        return null;
    }
    private static void sameResult(AttackResult expected, AttackResult actual) {
        assertEquals(expected.resultType, actual.resultType);
        assertEquals(Float.floatToRawIntBits(expected.damage), Float.floatToRawIntBits(actual.damage));
    }
    @Test void realDefaultStateMatchesNoPatchResultForFiniteAmounts() {
        var patch = fixture(false, false);
        for (float amount : new float[]{0, 1, 7.25f, 100}) {
            sameResult(AttackResult.success(amount), patch.tryHurt(source(), amount));
        }
        assertFalse(patch.overrideRender());
        assertFalse(patch.isStunned());
    }
    @Test void realStateCanChangeResultButPassthroughMatchesAbsentPatch() {
        var patch = fixture(false, false);
        var passthrough = fixture(false, true);
        for (var result : List.of(AttackResult.ResultType.BLOCKED, AttackResult.ResultType.MISSED)) {
            // No mutation of EF DEFAULT_STATE or any globally shared state.
            var state = new EntityState(null) {
                @Override public AttackResult.ResultType attackResult(DamageSource ignored) { return result; }
            };
            patch.updateEntityState(state);
            passthrough.updateEntityState(state);
            assertEquals(result, patch.tryHurt(source(), 7).resultType);
            sameResult(AttackResult.success(7), passthrough.tryHurt(source(), 7));
        }
    }
    @Test void unusualAmountsAreNotNormalizedByPassthrough() {
        var patch = fixture(false, true);
        for (float f : new float[]{-1f, -0f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
            sameResult(AttackResult.success(f), patch.tryHurt(source(), f));
        // These inputs are boundary comparisons only, not legitimate damage or game behavior.
    }
    @Test void serverDetachedAnimatorUsesRealInitAndExplicitEmptyMotions() {
        var patch = fixture(false, false);
        var animator = patch.prepareAnimator(true);
        assertSame(animator, patch.getAnimator());
        assertSame(Animations.EMPTY_ANIMATION, animator.getLivingAnimation(LivingMotions.IDLE, null));
        assertSame(Animations.EMPTY_ANIMATION, animator.getLivingAnimation(LivingMotions.DEATH, null));
        animator.postInit();
        assertEquals(12, patch.getArmature().getJointNumber());
    }
    @Test void clientDetachedAnimatorUsesRealInitAndExplicitEmptyMotions() {
        var patch = fixture(true, false);
        var animator = patch.prepareAnimator(true);
        assertSame(Animations.EMPTY_ANIMATION, animator.getLivingAnimation(LivingMotions.IDLE, null));
        animator.postInit();
        assertSame(animator, patch.getAnimator());
        assertEquals(12, patch.getArmature().getJointNumber());
    }
    @Test void inheritedDeathRequestsAnimationEvenWithoutRendererOverride() {
        var patch = fixture(false, false);
        patch.useRecordingDeathAnimator();
        assertFalse(patch.overrideRender());
        patch.invokeDeathForFixture();
        assertEquals(1, patch.deathCalls);
        assertEquals(LivingMotions.DEATH, patch.currentLivingMotion);
        // Existing EF default selection is observed without executing the clip.
        assertSame(Animations.BIPED_DEATH, patch.deathAccessor);
    }

    private static ClassNode read(String name) throws IOException {
        try (var in = GenericPatchContractTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(in, name);
            var node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
    private static MethodNode method(String owner, String name, Predicate<MethodNode> filter) throws IOException {
        return read(owner).methods.stream().filter(m -> m.name.equals(name) && filter.test(m)).findFirst().orElseThrow();
    }
    private static boolean hasCall(MethodNode m, String name) {
        return Arrays.stream(m.instructions.toArray()).anyMatch(n -> n instanceof MethodInsnNode a && a.name.equals(name));
    }
    private static int index(MethodNode m, Predicate<AbstractInsnNode> p) {
        var all = m.instructions.toArray();
        for (int i=0;i<all.length;i++) if(p.test(all[i])) return i;
        fail("missing instruction in " + m.name); return -1;
    }
    private static int call(MethodNode m, String name) {
        return index(m,n -> n instanceof MethodInsnNode a && a.name.equals(name));
    }
    private static int field(MethodNode m, String name) {
        return index(m,n -> n instanceof FieldInsnNode a && a.name.equals(name));
    }
    private static void ordered(MethodNode m, String... calls) {
        int last=-1;
        for(String name : calls) {
            int next=call(m,name); assertTrue(last<next, m.name+" "+name); last=next;
        }
    }
    @Test void actualIncomingEventHasPatchNullBranchAndDifferentCall() throws IOException {
        var m = method(NEO?NEO_EVENTS:FORGE_EVENTS, NEO?"onDamageIncomes":"attackEvent", x->hasCall(x,"tryHurt"));
        int tryHurt=call(m,"tryHurt"), success=call(m,"success");
        assertTrue(tryHurt<success);
        var instructions=m.instructions.toArray();
        assertTrue(Arrays.stream(instructions).anyMatch(n -> n instanceof JumpInsnNode j
                && j.getOpcode()==Opcodes.IFNULL && m.instructions.indexOf(j)<tryHurt
                && m.instructions.indexOf(j.label)>tryHurt && m.instructions.indexOf(j.label)<success));
        assertTrue(success<call(m,"dealtDamage"));
        var hurt=method(PATCH,"tryHurt",x->true);
        if(NEO) ordered(hurt,"postWithListener","isCanceled","attackResult","of");
        else ordered(hurt,"getEntityState","attackResult","of");
    }
    @Test void stunEventHasEffectsBeforeVirtualApplyStun() throws IOException {
        var m=read(NEO?NEO_EVENTS:FORGE_EVENTS).methods.stream()
                .filter(x->hasCall(x,"applyStun")&&hasCall(x,"setStunReductionOnHit")).findFirst().orElseThrow();
        ordered(m,"playSound","spawnParticleWithArgument","setStunReductionOnHit","applyStun");
        var apply=method(PATCH,"applyStun",x->true);
        assertTrue(Arrays.stream(apply.instructions.toArray()).anyMatch(n->n instanceof FieldInsnNode a
                && a.getOpcode()==Opcodes.PUTFIELD && a.owner.equals("net/minecraft/world/entity/LivingEntity")));
        var reduction=method(HURTABLE,"setStunReductionOnHit",x->true);
        for (String name : List.of("stunReductionDecreases", "stunTimeReduction"))
            assertTrue(Arrays.stream(reduction.instructions.toArray()).anyMatch(n -> n instanceof FieldInsnNode a
                    && a.getOpcode()==Opcodes.PUTFIELD && a.name.equals(name)));
    }
    @Test void weightTickDeathAndClientInitAreNotInert() throws IOException {
        var join=method(PATCH,"onJoinWorld",x->Arrays.stream(x.instructions.toArray()).anyMatch(n->n instanceof FieldInsnNode a&&a.name.equals("WEIGHT")));
        assertTrue(field(join,"WEIGHT")>=0);
        assertTrue(Arrays.stream(join.instructions.toArray()).anyMatch(n->n instanceof MethodInsnNode a
                && a.owner.equals("net/minecraft/world/entity/ai/attributes/AttributeInstance") && a.desc.equals("(D)V")));
        var tick=method(PATCH,NEO?"preTick":"tick",x->true);
        assertTrue(hasCall(tick,"tick"));
        assertTrue(hasCall(method(PATCH,"onDeath",x->hasCall(x,"playDeathAnimation")),"playDeathAnimation"));
        assertTrue(field(method(ANIMATOR,"playDeathAnimation",x->true),"BIPED_DEATH")>=0);
        ordered(method(CLIENT,"postInit",x->true),"postInit","setCurrentMotionsAsDefault","get","playAnimationInstantly");
    }
    @Test void realRegistrationAndInitFailureBoundaryHasNoImplicitTransaction() throws IOException {
        var register=method(ARMATURES,"registerEntityTypeArmature",x->true);
        assertTrue(field(register,"ENTITY_TYPE_ARMATURE_MAPPER")<call(register,"put"));
        assertFalse(hasCall(register,"putIfAbsent"));
        ordered(method(ARMATURES,"getArmatureFor",x->true),"getOriginal","get","deepCopy");
        var init=method(PATCH,"onConstructed",x->hasCall(x,"getArmatureFor"));
        ordered(init,"getArmatureFor","getAnimator","initAnimator","postInit");
        if(NEO) {
            var holder=method(PROVIDERS+"AttachmentEntityPatchProvider","<init>",x->hasCall(x,"getCapability"));
            assertTrue(call(holder,"getCapability")<field(holder,"entitypatch"));
            assertFalse(hasCall(holder,"onConstructed"));
            var later=read(NEO_EVENTS).methods.stream().filter(x->x.name.startsWith("lambda$onConstruct")&&hasCall(x,"onConstructed")).findFirst().orElseThrow();
            ordered(later,"uninitialized","onConstructed");
            assertTrue(later.tryCatchBlocks.isEmpty());
            var provider=method(PROVIDERS+"CommonEntityPatchProvider","getCapability",x->hasCall(x,"getOrDefault"));
            assertTrue(field(provider,"datapackCapabilities")<field(provider,"capabilities"));
        } else {
            var attach=method(EF+"events/CapabilityEvents","attachEntityCapability",x->hasCall(x,"onConstructed"));
            ordered(attach,"onConstructed","addCapability");
            int construct=call(attach,"onConstructed");
            assertFalse(attach.tryCatchBlocks.stream().anyMatch(b->attach.instructions.indexOf(b.start)<=construct
                    && construct<attach.instructions.indexOf(b.end)));
            var provider=method(PROVIDERS+"EntityPatchProvider","<init>",x->true);
            assertTrue(field(provider,"CUSTOM_CAPABILITIES")<field(provider,"CAPABILITIES"));
        }
    }
}
