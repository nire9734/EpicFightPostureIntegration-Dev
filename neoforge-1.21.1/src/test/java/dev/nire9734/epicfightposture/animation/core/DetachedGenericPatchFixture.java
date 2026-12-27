package dev.nire9734.epicfightposture.animation.core;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.ServerAnimator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.animation.ClientAnimator;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.Faction;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

/** Non-publishable fixture. No Entity, no registry writes, no live Tick.
 * The production constructor/onConstructed/onJoinWorld are deliberately NOT certified by this object. */
final class DetachedGenericPatchFixture extends LivingEntityPatch<LivingEntity> {
    private final boolean client;
    private final boolean passthrough;
    DetachedGenericPatchFixture(Armature independentArmature, boolean client, boolean passthrough) {
        super(null);
        this.armature = independentArmature;
        this.client = client;
        this.passthrough = passthrough;
    }
    @Override public boolean isFakeEntity() { return true; }
    @Override public boolean isLogicalClient() { return client; }
    @Override public boolean overrideRender() { return false; }
    @Override public void updateMotion(boolean considerInaction) { /* no real Entity */ }
    @Override public AssetAccessor<? extends StaticAnimation> getHitAnimation(StunType type) { return null; }
    @Override public Faction getFaction() { return null; } // fixture only; no faction/renderer calls
    @Override public OpenMatrix4f getModelMatrix(float partialTick) { return new OpenMatrix4f(); }
    @Override public AttackResult tryHurt(DamageSource source, float amount) {
        return passthrough ? AttackResult.success(amount) : super.tryHurt(source, amount);
    }
    Animator prepareAnimator(boolean withEmptyMotions) {
        // Explicit detached API: no type mapper and no calling onConstructed(null).
        animator = client ? new ClientAnimator(this) : new ServerAnimator(this);
        super.initAnimator(animator);
        if (withEmptyMotions) {
            animator.addLivingAnimation(LivingMotions.IDLE, Animations.EMPTY_ANIMATION);
            animator.addLivingAnimation(LivingMotions.DEATH, Animations.EMPTY_ANIMATION);
        }
        return animator;
    }
    void invokeDeathForFixture() { super.onDeath(null); }
    void useRecordingDeathAnimator() {
        animator = new ServerAnimator(this) {
            @Override public void playAnimation(AssetAccessor<? extends StaticAnimation> animation, float convertTimeModifier) {
                deathCalls++;
                deathAccessor = animation;
            }
        };
    }
    int deathCalls;
    AssetAccessor<? extends StaticAnimation> deathAccessor;
}
