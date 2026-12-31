package dev.nire9734.epicfightposture.neoforge.compat;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryRuntime;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import yesman.epicfight.registry.entries.EpicFightAttachmentTypes;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.GlobalMobPatch;
import yesman.epicfight.world.capabilities.provider.AttachmentEntityPatchProvider;

/**
 * Refresh the Epic Fight attachment on EFPI-owned, already-loaded mobs.
 * Only an empty attachment or Epic Fight's exact generic GlobalMobPatch fallback
 * may be replaced; all native/addon patches remain untouched.
 *
 * <p>In Epic Fight 21.17, {@code EpicFightAttributes$EventBus} only attaches
 * {@code epicfight:weight} to a fixed list of vanilla mobs, while
 * {@code LivingEntityPatch#onJoinWorld} dereferences {@code getAttribute(WEIGHT)}.
 * When a modded mob lacks {@code WEIGHT}, {@link #refreshMob} installs it via a
 * scoped copy of {@link AttributeSupplier} and rolls back atomically on failure.</p>
 */
public final class NeoForgeExistingPatchRefresh {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean attrReflectionAttempted;
    private static Field supplierField;
    private static Field attributesField;
    private static Field toSyncField;
    private static Field toUpdateField;
    private static Field supplierInstancesField;
    private static Constructor<AttributeSupplier> supplierCtor;

    static final class AttributeSnapshot {
        private final AttributeMap map;
        private final AttributeSupplier previousSupplier;
        private final boolean wrappedSupplier;
        private final Holder<Attribute> weightAttr;
        private final Map<Holder<Attribute>, AttributeInstance> instances;
        private final Set<AttributeInstance> toSync;
        private final Set<AttributeInstance> toUpdate;
        private final boolean hadWeight;
        private final AttributeInstance previousWeight;
        private final double previousWeightBase;
        private final boolean weightWasSync;
        private final boolean weightWasUpdate;

        AttributeSnapshot(
                AttributeMap map,
                AttributeSupplier previousSupplier,
                boolean wrappedSupplier,
                Holder<Attribute> weightAttr,
                Map<Holder<Attribute>, AttributeInstance> instances,
                Set<AttributeInstance> toSync,
                Set<AttributeInstance> toUpdate,
                boolean hadWeight,
                AttributeInstance previousWeight,
                double previousWeightBase,
                boolean weightWasSync,
                boolean weightWasUpdate) {
            this.map = map;
            this.previousSupplier = previousSupplier;
            this.wrappedSupplier = wrappedSupplier;
            this.weightAttr = weightAttr;
            this.instances = instances;
            this.toSync = toSync;
            this.toUpdate = toUpdate;
            this.hadWeight = hadWeight;
            this.previousWeight = previousWeight;
            this.previousWeightBase = previousWeightBase;
            this.weightWasSync = weightWasSync;
            this.weightWasUpdate = weightWasUpdate;
        }

        /**
         * M-19R1: Returns {@code true} only if EVERY restoration step completed
         * without error; {@code false} signals callers to quarantine the entity.
         * M-17R: Restores {@code attributesToSync}/{@code attributesToUpdate}
         * symmetrically (both removing newly added flags and re-adding lost ones).
         */
        boolean restore() {
            boolean complete = true;
            if (wrappedSupplier && supplierField != null) {
                try {
                    supplierField.set(map, previousSupplier);
                } catch (IllegalAccessException | RuntimeException ex) {
                    complete = false;
                    LOGGER.warn("EFPI NeoForge attribute rollback could not restore supplier", ex);
                }
            }
            if (instances != null) {
                AttributeInstance current = null;
                try {
                    current = instances.get(weightAttr);
                } catch (RuntimeException ex) {
                    complete = false;
                    LOGGER.warn("EFPI NeoForge attribute rollback could not inspect WEIGHT instance", ex);
                }
                if (!hadWeight) {
                    try {
                        instances.remove(weightAttr);
                    } catch (RuntimeException ex) {
                        complete = false;
                        LOGGER.warn("EFPI NeoForge attribute rollback could not remove created WEIGHT", ex);
                    }
                    if (current != null && toSync != null) {
                        try { toSync.remove(current); } catch (RuntimeException ex) {
                            complete = false;
                            LOGGER.warn("EFPI NeoForge attribute rollback could not clean attributesToSync", ex);
                        }
                    }
                    if (current != null && toUpdate != null) {
                        try { toUpdate.remove(current); } catch (RuntimeException ex) {
                            complete = false;
                            LOGGER.warn("EFPI NeoForge attribute rollback could not clean attributesToUpdate", ex);
                        }
                    }
                } else if (previousWeight != null) {
                    if (Double.isFinite(previousWeightBase)) {
                        try { previousWeight.setBaseValue(previousWeightBase); } catch (RuntimeException ex) {
                            complete = false;
                            LOGGER.warn("EFPI NeoForge attribute rollback could not restore WEIGHT base value", ex);
                        }
                    }
                    if (toSync != null) {
                        try {
                            if (weightWasSync) toSync.add(previousWeight);
                            else toSync.remove(previousWeight);
                        } catch (RuntimeException ex) {
                            complete = false;
                            LOGGER.warn("EFPI NeoForge attribute rollback could not restore attributesToSync", ex);
                        }
                    }
                    if (toUpdate != null) {
                        try {
                            if (weightWasUpdate) toUpdate.add(previousWeight);
                            else toUpdate.remove(previousWeight);
                        } catch (RuntimeException ex) {
                            complete = false;
                            LOGGER.warn("EFPI NeoForge attribute rollback could not restore attributesToUpdate", ex);
                        }
                    }
                }
            }
            return complete;
        }
    }

    private static synchronized boolean resolveAttributeReflection() {
        if (attrReflectionAttempted) {
            return supplierField != null && supplierInstancesField != null && supplierCtor != null;
        }
        attrReflectionAttempted = true;
        try {
            supplierField = AttributeMap.class.getDeclaredField("supplier");
            supplierField.setAccessible(true);
            attributesField = AttributeMap.class.getDeclaredField("attributes");
            attributesField.setAccessible(true);
            toSyncField = AttributeMap.class.getDeclaredField("attributesToSync");
            toSyncField.setAccessible(true);
            toUpdateField = AttributeMap.class.getDeclaredField("attributesToUpdate");
            toUpdateField.setAccessible(true);
            supplierInstancesField = AttributeSupplier.class.getDeclaredField("instances");
            supplierInstancesField.setAccessible(true);
            supplierCtor = AttributeSupplier.class.getDeclaredConstructor(Map.class);
            supplierCtor.setAccessible(true);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOGGER.warn("EFPI NeoForge AttributeMap reflection unavailable; modded mobs missing epicfight:weight cannot be auto-wrapped", ex);
            return false;
        }
    }

    /**
     * M-17: Always captures an {@link AttributeSnapshot} for {@code weightAttr}
     * (whether missing or pre-existing), wrapping {@link AttributeSupplier} only
     * when {@code weightAttr} is absent.
     */
    @SuppressWarnings("unchecked")
    static AttributeSnapshot captureAndEnsureWeight(AttributeMap attrMap, Holder<Attribute> weightAttr) {
        if (attrMap == null || weightAttr == null) {
            return null;
        }
        if (!resolveAttributeReflection()) {
            return null;
        }
        try {
            boolean missing = !attrMap.hasAttribute(weightAttr);
            AttributeSupplier previousSupplier = (AttributeSupplier) supplierField.get(attrMap);
            Map<Holder<Attribute>, AttributeInstance> instances =
                    (Map<Holder<Attribute>, AttributeInstance>) attributesField.get(attrMap);
            Set<AttributeInstance> toSync = (Set<AttributeInstance>) toSyncField.get(attrMap);
            Set<AttributeInstance> toUpdate = (Set<AttributeInstance>) toUpdateField.get(attrMap);
            boolean hadWeight = instances != null && instances.containsKey(weightAttr);
            AttributeInstance prevWeight = hadWeight ? instances.get(weightAttr) : null;
            double prevWeightBase = prevWeight != null ? prevWeight.getBaseValue() : Double.NaN;
            boolean wasSync = prevWeight != null && toSync != null && toSync.contains(prevWeight);
            boolean wasUpdate = prevWeight != null && toUpdate != null && toUpdate.contains(prevWeight);

            boolean wrappedSupplier = false;
            if (missing) {
                Map<Holder<Attribute>, AttributeInstance> prevDefaults =
                        (Map<Holder<Attribute>, AttributeInstance>) supplierInstancesField.get(previousSupplier);
                Map<Holder<Attribute>, AttributeInstance> copied = new HashMap<>(prevDefaults);
                copied.putIfAbsent(weightAttr, new AttributeInstance(weightAttr, ignored -> {}));
                AttributeSupplier expanded = supplierCtor.newInstance(copied);
                supplierField.set(attrMap, expanded);
                wrappedSupplier = true;
            }
            return new AttributeSnapshot(attrMap, previousSupplier, wrappedSupplier, weightAttr,
                    instances, toSync, toUpdate, hadWeight, prevWeight, prevWeightBase, wasSync, wasUpdate);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOGGER.warn("EFPI NeoForge could not snapshot/ensure epicfight:weight on AttributeMap", ex);
            return null;
        }
    }

    public static RendererDiscoveryRuntime.LiveRefresh refresh(MinecraftServer server,
                                                               Set<ResourceLocation> affectedTypes) {
        if (server == null || !server.isSameThread()) {
            LOGGER.warn("EFPI live NeoForge patch refresh skipped: not on the server thread");
            return new RendererDiscoveryRuntime.LiveRefresh(0, 1);
        }
        if (affectedTypes.isEmpty()) {
            return new RendererDiscoveryRuntime.LiveRefresh(0, 0);
        }
        int updated = 0;
        int deferred = 0;
        int failed = 0;
        Set<EntityType<?>> targets = new HashSet<>();
        for (ResourceLocation id : affectedTypes) {
            BuiltInRegistries.ENTITY_TYPE.getOptional(id).ifPresent(targets::add);
        }
        AttachmentType<AttachmentEntityPatchProvider> attachment = EpicFightAttachmentTypes.ENTITY_PATCH.get();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof Mob mob) || mob.isRemoved()
                        || !targets.contains(mob.getType())
                        || !NeoForgeAutoCompatibility.isOwnedByEfpi(mob.getType())
                        || !NeoForgeAutoCompatibility.isEnabled(mob.getType())) {
                    continue;
                }
                ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
                boolean readyForResync = !NeoForgeAutoCompatibility.hasPendingArmatureUpdate(typeId)
                        && !NeoForgeMultipartParentBridge.isQuarantined(mob);
                try {
                    InstallResult result = refreshMob(mob, level, attachment);
                    if (result == InstallResult.UPDATED) {
                        updated++;
                        if (readyForResync) {
                            dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureSync.resyncAfterApproval(mob);
                        }
                    } else if (result == InstallResult.SKIPPED_OWNED_READY) {
                        // C-08: ensure clients that ran StartTracking before approval receive
                        // the initial Posture snapshot without waiting for a reconnect.
                        if (readyForResync) {
                            dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureSync.resyncAfterApproval(mob);
                        }
                    } else if (result == InstallResult.DEFERRED) {
                        deferred++;
                        LOGGER.info("EFPI NeoForge deferred live patch refresh for {} ({}) while HOLD_STABILIZING; will attach after stabilization",
                                mob.getType(), mob.getUUID());
                    }
                } catch (RuntimeException exception) {
                    failed++;
                    LOGGER.warn("EFPI could not initialize a live Epic Fight patch for {} ({})",
                            mob.getType(), mob.getUUID(), exception);
                }
            }
        }
        if (updated > 0 || deferred > 0 || failed > 0) {
            LOGGER.info("EFPI NeoForge live patch refresh: {} existing mobs updated, {} deferred, {} failed",
                    updated, deferred, failed);
        }
        return new RendererDiscoveryRuntime.LiveRefresh(updated, failed);
    }

    /** Refreshes a single already-spawned mob on either Server or Client side. */
    public static boolean refreshSingle(Mob mob, Level level) {
        if (mob == null || level == null || mob.isRemoved()
                || !NeoForgeAutoCompatibility.isOwnedByEfpi(mob.getType())
                || !NeoForgeAutoCompatibility.isEnabled(mob.getType())) {
            return false;
        }
        try {
            AttachmentType<AttachmentEntityPatchProvider> attachment = EpicFightAttachmentTypes.ENTITY_PATCH.get();
            return refreshMob(mob, level, attachment) == InstallResult.UPDATED;
        } catch (RuntimeException exception) {
            LOGGER.warn("EFPI could not attach live NeoForge patch to {} ({}) side={}",
                    mob.getType(), mob.getUUID(), level.isClientSide() ? "CLIENT" : "SERVER", exception);
            return false;
        }
    }

    /**
     * Resyncs Posture HUD state for already-loaded, eligible, initialized EFPI-owned
     * mobs after a deferred combat update finishes (C-08). Never touches foreign,
     * uninitialized, quarantined, or still-deferred entities.
     */
    public static void resyncApprovedType(MinecraftServer server, ResourceLocation id) {
        if (server == null || id == null || !server.isSameThread()) {
            return;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null
                || !NeoForgeAutoCompatibility.isOwnedByEfpi(type)
                || !NeoForgeAutoCompatibility.isEnabled(type)
                || NeoForgeAutoCompatibility.hasPendingArmatureUpdate(id)) {
            return;
        }
        AttachmentType<AttachmentEntityPatchProvider> attachment = EpicFightAttachmentTypes.ENTITY_PATCH.get();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof Mob mob) || mob.isRemoved() || mob.getType() != type) {
                    continue;
                }
                if (NeoForgeMultipartParentBridge.isQuarantined(mob)) {
                    continue;
                }
                EntityPatch<?> current = mob.getData(attachment).getCapability();
                boolean patchReady = isOurPatch(current)
                        && ((NeoForgeOwnedPatch) current).initialization().ready()
                        && !current.uninitialized();
                if (dev.nire9734.epicfightposture.PostureSyncTracker.shouldResyncExistingPatch(
                        true, true, isOurPatch(current), patchReady,
                        patchReady && NeoForgeAutoCompatibility.canUsePatch(current),
                        NeoForgeMultipartParentBridge.isQuarantined(mob), false)) {
                    dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureSync.resyncAfterApproval(mob);
                }
            }
        }
    }

    private enum InstallResult { UPDATED, DEFERRED, SKIPPED_OWNED_READY, SKIPPED_FOREIGN }

    private static InstallResult refreshMob(Mob mob, Level level,
                                            AttachmentType<AttachmentEntityPatchProvider> attachment) {
        AttachmentEntityPatchProvider previous = mob.getData(attachment);
        EntityPatch<?> current = previous.getCapability();
        if (current != null && current.getClass() != GlobalMobPatch.class) {
            // Only finish an EFPI-owned patch that already exists but was never initialized.
            if (!isOurPatch(current)) return InstallResult.SKIPPED_FOREIGN;
            NeoForgeOwnedPatch owned = (NeoForgeOwnedPatch) current;
            if (owned.initialization().failed()) throw new IllegalStateException("Existing EFPI patch previously failed initialization; unsafe to retry");
            if (owned.initialization().ready() && !current.uninitialized()) {
                return NeoForgeAutoCompatibility.canUsePatch(current)
                        ? InstallResult.SKIPPED_OWNED_READY
                        : InstallResult.SKIPPED_FOREIGN;
            }
            // M-18/M-19R1: capture/ensure WEIGHT and quarantine if restore is incomplete.
            AttributeSnapshot retrySnapshot = captureAndEnsureWeight(mob.getAttributes(), EpicFightAttributes.WEIGHT);
            try {
                initialize(current, mob, level);
                return InstallResult.UPDATED;
            } catch (RuntimeException | Error exception) {
                if (retrySnapshot != null && !retrySnapshot.restore()) {
                    NeoForgeMultipartParentBridge.quarantineFailedRefresh(mob);
                    LOGGER.warn("EFPI NeoForge retry attribute rollback incomplete; quarantined {}", mob.getUUID());
                }
                throw exception;
            }
        }

        AttachmentEntityPatchProvider fresh = new AttachmentEntityPatchProvider(mob);
        EntityPatch<?> patch = fresh.getCapability();
        if (!isOurPatch(patch)) {
            if (patch == null && NeoForgeMultipartParentBridge.isTransientHoldStabilizing(mob)) {
                return InstallResult.DEFERRED;
            }
            throw new IllegalStateException("EFPI registry no longer produces its lightweight patch");
        }
        if (!NeoForgeAutoCompatibility.isOwnedByEfpi(mob.getType()) || mob.getData(attachment) != previous)
            throw new IllegalStateException("Provider/attachment changed before EFPI install");
        AttributeSnapshot attrSnapshot = captureAndEnsureWeight(mob.getAttributes(), EpicFightAttributes.WEIGHT);
        try {
            mob.setData(attachment, fresh);
            initialize(patch, mob, level);
            return InstallResult.UPDATED;
        } catch (RuntimeException | Error exception) {
            // M-19R1/M-19R2: always verify actual attachment state even if setData threw midway,
            // check AttributeSnapshot.restore() return value, and quarantine on any incomplete restore.
            boolean incomplete = false;
            try {
                if (mob.getData(attachment) == fresh) {
                    mob.setData(attachment, previous);
                }
            } catch (RuntimeException | Error restoreFailure) {
                incomplete = true;
                LOGGER.warn("EFPI NeoForge could not restore previous attachment for {}", mob.getUUID(), restoreFailure);
            }
            if (attrSnapshot != null && !attrSnapshot.restore()) {
                incomplete = true;
                LOGGER.warn("EFPI NeoForge attribute rollback incomplete for {}", mob.getUUID());
            }
            if (incomplete) {
                NeoForgeMultipartParentBridge.quarantineFailedRefresh(mob);
            }
            throw exception;
        }
    }

    private static boolean isOurPatch(EntityPatch<?> patch) {
        return patch instanceof NeoForgeLightweightHumanoidPatch<?>
                || patch instanceof NeoForgeLightweightSpiderPatch<?>;
    }

    @SuppressWarnings("unchecked")
    private static void initialize(EntityPatch<?> patch, Mob mob, Level level) {
        EntityPatch<Mob> typed = (EntityPatch<Mob>) patch;
        typed.onConstructed(mob);
        typed.onJoinWorld(mob, level, true);
        if (typed.uninitialized() || !((NeoForgeOwnedPatch) patch).initialization().ready()) {
            throw new IllegalStateException("New Epic Fight patch did not initialize");
        }
    }

    private NeoForgeExistingPatchRefresh() {}
}
