package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.spider.LightweightSpiderPatch;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.CapabilityProvider;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.GlobalMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.provider.EntityPatchProvider;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributeSupplier;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Attach EFPI-owned Epic Fight patches to mobs already present when an operator
 * confirms renderer compatibility. No entity is unloaded, replaced or respawned.
 *
 * <p>Forge normally attaches EntityPatchProvider during entity construction.
 * Existing entities have already passed that event. Epic Fight normally leaves
 * its generic GlobalMobPatch in their dispatcher before renderer approval, so
 * we replace only that fallback provider. If no patch exists we append our
 * provider, preserving all unrelated capabilities and serialized data.
 * Every unsuccessful per-mob installation is rolled back.</p>
 */
final class ForgeExistingPatchRefresh {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static Field dispatcherField;
    private static Field providersField;
    private static Field attributeSupplierField;
    private static Field attributeMapInstancesField;
    private static Field attributeMapDirtyField;
    private static boolean reflectionUnavailable;

    /**
     * Minimal, non-destructive snapshot of the exact AttributeMap entries that
     * {@link LivingEntityPatch#onJoinWorld} can touch ({@code supplier},
     * {@code WEIGHT} instance/base value, and its membership in
     * {@code dirtyAttributes}). Existing unrelated attributes and modifiers
     * are never cleared or rewritten.
     */
    static final class AttributeSnapshot {
        final AttributeMap map;
        final AttributeSupplier previousSupplier;
        final boolean wrappedSupplier;
        final Attribute weightAttr;
        final Map<Attribute, AttributeInstance> instances;
        final Set<AttributeInstance> dirty;
        final boolean hadWeightInstance;
        final AttributeInstance previousWeightInstance;
        final double previousWeightBase;
        final boolean weightWasDirty;

        AttributeSnapshot(AttributeMap map,
                          AttributeSupplier previousSupplier,
                          boolean wrappedSupplier,
                          Attribute weightAttr,
                          Map<Attribute, AttributeInstance> instances,
                          Set<AttributeInstance> dirty,
                          boolean hadWeightInstance,
                          AttributeInstance previousWeightInstance,
                          double previousWeightBase,
                          boolean weightWasDirty) {
            this.map = map;
            this.previousSupplier = previousSupplier;
            this.wrappedSupplier = wrappedSupplier;
            this.weightAttr = weightAttr;
            this.instances = instances;
            this.dirty = dirty;
            this.hadWeightInstance = hadWeightInstance;
            this.previousWeightInstance = previousWeightInstance;
            this.previousWeightBase = previousWeightBase;
            this.weightWasDirty = weightWasDirty;
        }

        void restore(Field supplierField) throws IllegalAccessException {
            if (hadWeightInstance && previousWeightInstance != null) {
                if (Double.compare(previousWeightInstance.getBaseValue(), previousWeightBase) != 0) {
                    previousWeightInstance.setBaseValue(previousWeightBase);
                }
                if (!weightWasDirty && dirty != null) {
                    dirty.remove(previousWeightInstance);
                }
            } else if (!hadWeightInstance && instances != null) {
                AttributeInstance created = instances.remove(weightAttr);
                if (created != null && dirty != null) {
                    dirty.remove(created);
                }
            }
            if (wrappedSupplier && supplierField != null) {
                supplierField.set(map, previousSupplier);
            }
        }
    }

    static RendererDiscoveryRuntime.LiveRefresh refresh(MinecraftServer server,
                                                        Set<ResourceLocation> affectedTypes) {
        if (server == null || !server.isSameThread()) {
            LOGGER.warn("EFPI live Forge patch refresh skipped: not on the server thread");
            return new RendererDiscoveryRuntime.LiveRefresh(0, 1);
        }
        if (affectedTypes.isEmpty()) {
            return new RendererDiscoveryRuntime.LiveRefresh(0, 0);
        }
        if (!resolveReflection()) {
            return new RendererDiscoveryRuntime.LiveRefresh(0, 1);
        }
        Set<EntityType<?>> targets = new HashSet<>();
        for (ResourceLocation id : affectedTypes) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type != null) targets.add(type);
        }
        int updated = 0;
        int deferred = 0;
        int failed = 0;
        int loadedMobs = 0;
        int compatibleMobs = 0;
        int ownedMobs = 0;
        int alreadyPatched = 0;
        int replaceableFallbacks = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof Mob mob) || mob.isRemoved()) {
                    continue;
                }
                loadedMobs++;
                if (!targets.contains(mob.getType())) continue;
                if (!VanillaHumanoidCompat.isCompatibilityEnabled(mob.getType())) continue;
                compatibleMobs++;
                if (EpicFightPatchOwnership.state(mob.getType()) != EpicFightPatchOwnership.State.OWNED) continue;
                ownedMobs++;
                ResourceLocation typeId = EntityType.getKey(mob.getType());
                boolean deferredType = VanillaHumanoidCompat.hasPendingArmatureUpdate(typeId);
                boolean quarantined = ForgeMultipartParentBridge.isQuarantined(mob);
                // Only Epic Fight's exact generic fallback may be replaced.
                // Keep genuine native/addon patches, including subclasses of GlobalMobPatch.
                EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
                if (existing != null && existing.getClass() != GlobalMobPatch.class) {
                    alreadyPatched++;
                    if (dev.nire9734.epicfightposture.PostureSyncTracker.shouldResyncExistingPatch(
                            true, true, isOurPatch(existing), isPatchInitialized(existing),
                            true, quarantined, deferredType)) {
                        // C-08: ensure clients that ran StartTracking before approval receive
                        // the initial Posture snapshot without waiting for a reconnect.
                        dev.nire9734.epicfightposture.sync.PostureSyncEvents.resyncAfterApproval(mob);
                    }
                    LOGGER.debug("EFPI kept existing Epic Fight patch {} for {} ({})",
                            existing.getClass().getName(), mob.getType(), mob.getUUID());
                    continue;
                }
                if (existing != null) replaceableFallbacks++;
                try {
                    InstallResult result = install(mob, level, existing);
                    if (result == InstallResult.UPDATED) {
                        updated++;
                        if (!quarantined && !deferredType) {
                            dev.nire9734.epicfightposture.sync.PostureSyncEvents.resyncAfterApproval(mob);
                        }
                    } else if (result == InstallResult.DEFERRED) {
                        deferred++;
                        LOGGER.info("EFPI deferred live patch refresh for {} ({}) while HOLD_STABILIZING; will attach after stabilization",
                                mob.getType(), mob.getUUID());
                    }
                } catch (ReflectiveOperationException | RuntimeException exception) {
                    failed++;
                    LOGGER.warn("EFPI could not attach a live Epic Fight patch to {} ({})",
                            mob.getType(), mob.getUUID(), exception);
                }
            }
        }
        LOGGER.info("EFPI Forge live patch refresh: {} loaded mobs, {} compatibility-enabled, "
                        + "{} EFPI-owned, {} replaceable fallback patches, {} retained patches, {} updated, {} deferred, {} failed",
                loadedMobs, compatibleMobs, ownedMobs, replaceableFallbacks, alreadyPatched, updated, deferred, failed);
        return new RendererDiscoveryRuntime.LiveRefresh(updated, failed);
    }

    /**
     * Refreshes a single already-spawned mob on either Server or Client using
     * the same ownership checks, Epic Fight attribute-supplier contract, and
     * atomic rollback guarantees as {@link #refresh}.
     */
    public static boolean refreshSingle(Mob mob, Level level) {
        if (mob == null || level == null || mob.isRemoved()) return false;
        if (!resolveReflection()) return false;
        if (!VanillaHumanoidCompat.isCompatibilityEnabled(mob.getType())) return false;
        if (EpicFightPatchOwnership.state(mob.getType()) != EpicFightPatchOwnership.State.OWNED) return false;
        EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
        if (existing != null && existing.getClass() != GlobalMobPatch.class) return false;
        try {
            return install(mob, level, existing) == InstallResult.UPDATED;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.warn("EFPI could not attach a live Epic Fight patch to {} ({}) side={}",
                    mob.getType(), mob.getUUID(), level.isClientSide() ? "CLIENT" : "SERVER", exception);
            return false;
        }
    }

    /**
     * Resyncs Posture HUD state for already-loaded, eligible, initialized EFPI-owned
     * mobs after a deferred combat update finishes (C-08). Never touches foreign,
     * uninitialized, quarantined, or still-deferred entities.
     */
    static void resyncApprovedType(MinecraftServer server, ResourceLocation id) {
        if (server == null || id == null || !server.isSameThread()) {
            return;
        }
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
        if (type == null
                || !VanillaHumanoidCompat.isCompatibilityEnabled(type)
                || EpicFightPatchOwnership.state(type) != EpicFightPatchOwnership.State.OWNED
                || VanillaHumanoidCompat.hasPendingArmatureUpdate(id)) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof Mob mob) || mob.isRemoved() || mob.getType() != type) {
                    continue;
                }
                if (ForgeMultipartParentBridge.isQuarantined(mob)) {
                    continue;
                }
                EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
                if (dev.nire9734.epicfightposture.PostureSyncTracker.shouldResyncExistingPatch(
                        true, true, isOurPatch(existing), isPatchInitialized(existing),
                        true, ForgeMultipartParentBridge.isQuarantined(mob), false)) {
                    dev.nire9734.epicfightposture.sync.PostureSyncEvents.resyncAfterApproval(mob);
                }
            }
        }
    }

    private static boolean isOurPatch(EntityPatch<?> patch) {
        return patch instanceof LightweightHumanoidPatch || patch instanceof LightweightSpiderPatch;
    }

    private static boolean isPatchInitialized(EntityPatch<?> patch) {
        return patch instanceof LivingEntityPatch<?> living && living.isInitialized();
    }

    private enum InstallResult { UPDATED, DEFERRED }

    @SuppressWarnings("unchecked")
    private static InstallResult install(Mob mob, Level level, EntityPatch<?> previousPatch)
            throws ReflectiveOperationException {
        // Resolve the candidate patch BEFORE mutating AttributeMap so transient
        // HOLD_STABILIZING leaves zero attribute or dispatcher side effects (FIX.5).
        EntityPatchProvider provider = new EntityPatchProvider(mob);
        EntityPatch<?> candidate = provider.get();
        if (!(candidate instanceof LightweightHumanoidPatch)
                && !(candidate instanceof LightweightSpiderPatch)) {
            if (candidate == null && ForgeMultipartParentBridge.isTransientHoldStabilizing(mob)) {
                return InstallResult.DEFERRED;
            }
            // A changed provider registry must not cause a foreign patch to be inserted.
            throw new IllegalStateException("EFPI registry no longer produces its lightweight patch");
        }
        // Ensure Epic Fight's official attribute-supplier wrapper is installed so
        // LivingEntityPatch.onJoinWorld/combat hooks see all EF default attributes
        // without overriding any existing attribute value.
        AttributeMap attrMap = mob.getAttributes();
        Attribute weightAttr = EpicFightAttributes.WEIGHT.get();
        AttributeSnapshot attrSnapshot = captureAndWrapAttributes(attrMap, weightAttr);

        CapabilityDispatcher previousDispatcher = null;
        ICapabilityProvider[] previousProviders = null;
        boolean dispatcherModified = false;
        try {
            LivingEntityPatch<net.minecraft.world.entity.LivingEntity> patch =
                    (LivingEntityPatch<net.minecraft.world.entity.LivingEntity>) candidate;
            // Epic Fight's construction event calls this before adding the provider.
            patch.onConstructed(mob);

            previousDispatcher = (CapabilityDispatcher) dispatcherField.get(mob);
            if (previousDispatcher == null) {
                CapabilityDispatcher appended = new CapabilityDispatcher(
                        Map.of(new ResourceLocation("epicfight_posture_integration", "live_entity_patch"), provider),
                        List.of());
                dispatcherField.set(mob, appended);
                dispatcherModified = true;
            } else {
                previousProviders = (ICapabilityProvider[]) providersField.get(previousDispatcher);
                if (previousProviders == null) {
                    throw new IllegalStateException("Forge capability provider array unavailable");
                }
                int replacementIndex = -1;
                if (previousPatch != null) {
                    for (int index = 0; index < previousProviders.length; index++) {
                        if (previousProviders[index] instanceof EntityPatchProvider previousProvider
                                && previousProvider.get() == previousPatch) {
                            if (replacementIndex != -1) {
                                throw new IllegalStateException("Multiple Epic Fight fallback providers found");
                            }
                            replacementIndex = index;
                        }
                    }
                    if (replacementIndex == -1) {
                        throw new IllegalStateException("Cannot identify the original Epic Fight fallback provider");
                    }
                }
                ICapabilityProvider[] expanded = Arrays.copyOf(previousProviders,
                        previousProviders.length + (replacementIndex < 0 ? 1 : 0));
                if (replacementIndex >= 0) {
                    expanded[replacementIndex] = provider;
                } else {
                    expanded[previousProviders.length] = provider;
                }
                providersField.set(previousDispatcher, expanded);
                dispatcherModified = true;
            }

            if (EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class) != candidate) {
                throw new IllegalStateException("New Epic Fight patch is not visible to capability lookups");
            }
            patch.onJoinWorld(mob, new EntityJoinLevelEvent(mob, level, true));
            if (!patch.isInitialized()) {
                throw new IllegalStateException("New Epic Fight patch did not initialize");
            }
            return InstallResult.UPDATED;
        } catch (ReflectiveOperationException | RuntimeException | Error failure) {
            // M-07R rollback: restore capability dispatcher AND AttributeMap
            // (supplier, WEIGHT instance/base value, and dirtyAttributes entry)
            // without disturbing unrelated attributes or modifiers.
            if (dispatcherModified) {
                if (previousDispatcher == null) {
                    dispatcherField.set(mob, null);
                } else {
                    providersField.set(previousDispatcher, previousProviders);
                }
            }
            attrSnapshot.restore(attributeSupplierField);
            throw failure;
        }
    }

    @SuppressWarnings("unchecked")
    private static AttributeSnapshot captureAndWrapAttributes(AttributeMap attrMap, Attribute weightAttr)
            throws IllegalAccessException {
        AttributeSupplier previousSupplier = (AttributeSupplier) attributeSupplierField.get(attrMap);
        Map<Attribute, AttributeInstance> attrInstances = attributeMapInstancesField == null
                ? null : (Map<Attribute, AttributeInstance>) attributeMapInstancesField.get(attrMap);
        Set<AttributeInstance> dirty = attributeMapDirtyField == null
                ? null : (Set<AttributeInstance>) attributeMapDirtyField.get(attrMap);
        boolean hadWeight = attrInstances != null && attrInstances.containsKey(weightAttr);
        AttributeInstance prevWeight = hadWeight ? attrInstances.get(weightAttr) : null;
        double prevWeightBase = prevWeight != null ? prevWeight.getBaseValue() : Double.NaN;
        boolean weightWasDirty = prevWeight != null && dirty != null && dirty.contains(prevWeight);
        boolean wrappedSupplier = false;
        if (!(previousSupplier instanceof EpicFightAttributeSupplier)) {
            attributeSupplierField.set(attrMap, new EpicFightAttributeSupplier(previousSupplier));
            wrappedSupplier = true;
        }
        return new AttributeSnapshot(attrMap, previousSupplier, wrappedSupplier, weightAttr,
                attrInstances, dirty, hadWeight, prevWeight, prevWeightBase, weightWasDirty);
    }

    private static synchronized boolean resolveReflection() {
        if (reflectionUnavailable) return false;
        if (dispatcherField != null && providersField != null && attributeSupplierField != null) return true;
        try {
            Field dispatcher = CapabilityProvider.class.getDeclaredField("capabilities");
            Field providers = CapabilityDispatcher.class.getDeclaredField("caps");
            Field supplier = null;
            Field instances = null;
            Field dirty = null;
            for (Field f : AttributeMap.class.getDeclaredFields()) {
                if (f.getType() == AttributeSupplier.class) {
                    if (supplier != null) {
                        throw new IllegalStateException("Ambiguous AttributeSupplier field on AttributeMap");
                    }
                    supplier = f;
                } else if (f.getType() == Map.class) {
                    if (instances != null) {
                        throw new IllegalStateException("Ambiguous Map field on AttributeMap");
                    }
                    instances = f;
                } else if (f.getType() == Set.class) {
                    if (dirty != null) {
                        throw new IllegalStateException("Ambiguous Set field on AttributeMap");
                    }
                    dirty = f;
                }
            }
            if (supplier == null) {
                throw new NoSuchFieldException("AttributeSupplier field not found on AttributeMap");
            }
            dispatcher.setAccessible(true);
            providers.setAccessible(true);
            supplier.setAccessible(true);
            if (instances != null) instances.setAccessible(true);
            if (dirty != null) dirty.setAccessible(true);
            dispatcherField = dispatcher;
            providersField = providers;
            attributeSupplierField = supplier;
            attributeMapInstancesField = instances;
            attributeMapDirtyField = dirty;
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            reflectionUnavailable = true;
            LOGGER.warn("EFPI cannot safely update existing Forge mobs without capability/attribute access", exception);
            return false;
        }
    }

    private ForgeExistingPatchRefresh() {}
}
