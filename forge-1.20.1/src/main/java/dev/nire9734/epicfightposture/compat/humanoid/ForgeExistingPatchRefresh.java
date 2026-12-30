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
    private static boolean reflectionUnavailable;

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
                // Only Epic Fight's exact generic fallback may be replaced.
                // Keep genuine native/addon patches, including subclasses of GlobalMobPatch.
                EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
                if (existing != null && existing.getClass() != GlobalMobPatch.class) {
                    alreadyPatched++;
                    LOGGER.debug("EFPI kept existing Epic Fight patch {} for {} ({})",
                            existing.getClass().getName(), mob.getType(), mob.getUUID());
                    continue;
                }
                if (existing != null) replaceableFallbacks++;
                try {
                    if (install(mob, level, existing)) {
                        updated++;
                    }
                } catch (ReflectiveOperationException | RuntimeException exception) {
                    failed++;
                    LOGGER.warn("EFPI could not attach a live Epic Fight patch to {} ({})",
                            mob.getType(), mob.getUUID(), exception);
                }
            }
        }
        LOGGER.info("EFPI Forge live patch refresh: {} loaded mobs, {} compatibility-enabled, "
                        + "{} EFPI-owned, {} replaceable fallback patches, {} retained patches, {} updated, {} failed",
                loadedMobs, compatibleMobs, ownedMobs, replaceableFallbacks, alreadyPatched, updated, failed);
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
            return install(mob, level, existing);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.warn("EFPI could not attach a live Epic Fight patch to {} ({}) side={}",
                    mob.getType(), mob.getUUID(), level.isClientSide() ? "CLIENT" : "SERVER", exception);
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean install(Mob mob, Level level, EntityPatch<?> previousPatch)
            throws ReflectiveOperationException {
        // Ensure Epic Fight's official attribute-supplier wrapper is installed so
        // LivingEntityPatch.onJoinWorld/combat hooks see all EF default attributes
        // without overriding any existing attribute value.
        AttributeMap attrMap = mob.getAttributes();
        AttributeSupplier previousSupplier = (AttributeSupplier) attributeSupplierField.get(attrMap);
        boolean wrappedSupplier = false;
        boolean hadWeightInstance = false;
        Attribute weightAttr = EpicFightAttributes.WEIGHT.get();
        Map<Attribute, AttributeInstance> attrInstances = attributeMapInstancesField == null
                ? null : (Map<Attribute, AttributeInstance>) attributeMapInstancesField.get(attrMap);
        if (!(previousSupplier instanceof EpicFightAttributeSupplier)) {
            hadWeightInstance = attrInstances != null && attrInstances.containsKey(weightAttr);
            attributeSupplierField.set(attrMap, new EpicFightAttributeSupplier(previousSupplier));
            wrappedSupplier = true;
        }

        CapabilityDispatcher previousDispatcher = null;
        ICapabilityProvider[] previousProviders = null;
        boolean dispatcherModified = false;
        try {
            EntityPatchProvider provider = new EntityPatchProvider(mob);
            EntityPatch<?> candidate = provider.get();
            if (!(candidate instanceof LightweightHumanoidPatch)
                    && !(candidate instanceof LightweightSpiderPatch)) {
                // A changed provider registry must not cause a foreign patch to be inserted.
                throw new IllegalStateException("EFPI registry no longer produces its lightweight patch");
            }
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
            return true;
        } catch (ReflectiveOperationException | RuntimeException | Error failure) {
            // M-07 rollback: restore original capability dispatcher AND original attribute supplier/state
            // across ALL failure paths (onConstructed, provider insertion, lookup check, and onJoinWorld).
            if (dispatcherModified) {
                if (previousDispatcher == null) {
                    dispatcherField.set(mob, null);
                } else {
                    providersField.set(previousDispatcher, previousProviders);
                }
            }
            if (wrappedSupplier) {
                attributeSupplierField.set(attrMap, previousSupplier);
                if (!hadWeightInstance && attrInstances != null) {
                    attrInstances.remove(weightAttr);
                }
            }
            throw failure;
        }
    }

    private static synchronized boolean resolveReflection() {
        if (reflectionUnavailable) return false;
        if (dispatcherField != null && providersField != null && attributeSupplierField != null) return true;
        try {
            Field dispatcher = CapabilityProvider.class.getDeclaredField("capabilities");
            Field providers = CapabilityDispatcher.class.getDeclaredField("caps");
            Field supplier = null;
            Field instances = null;
            for (Field f : AttributeMap.class.getDeclaredFields()) {
                if (f.getType() == AttributeSupplier.class) {
                    if (supplier != null) {
                        throw new IllegalStateException("Ambiguous AttributeSupplier field on AttributeMap");
                    }
                    supplier = f;
                } else if (f.getType() == Map.class && instances == null) {
                    instances = f;
                }
            }
            if (supplier == null) {
                throw new NoSuchFieldException("AttributeSupplier field not found on AttributeMap");
            }
            dispatcher.setAccessible(true);
            providers.setAccessible(true);
            supplier.setAccessible(true);
            if (instances != null) instances.setAccessible(true);
            dispatcherField = dispatcher;
            providersField = providers;
            attributeSupplierField = supplier;
            attributeMapInstancesField = instances;
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            reflectionUnavailable = true;
            LOGGER.warn("EFPI cannot safely update existing Forge mobs without capability/attribute access", exception);
            return false;
        }
    }

    private ForgeExistingPatchRefresh() {}
}
