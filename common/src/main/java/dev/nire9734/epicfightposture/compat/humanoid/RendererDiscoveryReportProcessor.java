package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/** Shared post-authentication discovery pipeline for Forge and NeoForge. */
public final class RendererDiscoveryReportProcessor {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Reset on server/bootstrap registry rebuild. Never carry registration assurances across worlds. */
    private static final AtomicLong registryGeneration = new AtomicLong();
    private static RendererDiscoveryStore.ActiveTargets lastVerified;
    private static Map<ResourceLocation, HumanoidJointPositions> lastVerifiedSkeletons = Map.of();
    private static boolean retryRequired;
    private static int lastReady;
    private static long lastBootstrapGeneration = -1;
    private static long lastRegistryGeneration = -1;

    /** Can be called from a registry event without acquiring the report processing lock. */
    public static void invalidateRuntimeValidation() {
        registryGeneration.incrementAndGet();
    }

    private static void forgetLastSuccess() {
        lastVerified = null;
        lastVerifiedSkeletons = Map.of();
        retryRequired = false;
        lastReady = 0;
    }

    public record Outcome(
            RendererDiscoveryShared.ValidationError validationError,
            RendererDiscoveryStore.UpdateResult report,
            RendererDiscoveryRuntime.ActivationUpdate activation,
            RendererDiscoveryRuntime.LiveRefresh refresh,
            RendererDiscoveryShared.OperatorNotice operatorNotice,
            Map<ResourceLocation, String> rejectedSkeletons) {
        public Outcome(
                RendererDiscoveryShared.ValidationError validationError,
                RendererDiscoveryStore.UpdateResult report,
                RendererDiscoveryRuntime.ActivationUpdate activation,
                RendererDiscoveryRuntime.LiveRefresh refresh,
                RendererDiscoveryShared.OperatorNotice operatorNotice) {
            this(validationError, report, activation, refresh, operatorNotice, Map.of());
        }

        public Outcome {
            rejectedSkeletons = rejectedSkeletons == null || rejectedSkeletons.isEmpty()
                    ? Map.of() : Map.copyOf(rejectedSkeletons);
        }

        public boolean accepted() {
            return report != null && report.accepted();
        }

        /** Identical server-log summary on both loaders. */
        public String acceptanceSummary(String operatorName) {
            if (!accepted()) throw new IllegalStateException("Renderer report was not accepted");
            String summary = "EFPI accepted renderer discovery from " + operatorName + ": "
                    + report.pendingVanillaCount() + " vanilla, "
                    + report.pendingExtendedCount() + " extended, "
                    + report.pendingSpiderCount() + " spiders, "
                    + report.conflictCount() + " conflicts; "
                    + activation.ready() + " runtime types ready, "
                    + activation.skipped() + " skipped; "
                    + refresh.updated() + " existing mobs updated, "
                    + refresh.failed() + " failed";
            if (!rejectedSkeletons.isEmpty()) {
                summary += "; rejectedSkeletons=" + rejectedSkeletons.size() + " " + rejectedSkeletons.keySet();
            }
            return summary;
        }
    }

    /** The loader must authenticate the OP and consume their nonce before calling this method. */
    public static synchronized Outcome process(
            UUID operator,
            String fingerprint,
            Set<ResourceLocation> inspected,
            Set<ResourceLocation> vanilla,
            Set<ResourceLocation> extended,
            Set<ResourceLocation> spider,
            Predicate<ResourceLocation> validEntity,
            BiPredicate<ResourceLocation, RendererDiscoveryRuntime.Kind> register,
            Function<Set<ResourceLocation>, RendererDiscoveryRuntime.LiveRefresh> refreshLoadedMobs) {
        return process(operator, fingerprint, inspected, vanilla, extended, spider,
                Map.of(), id -> null, (id, pos) -> false,
                validEntity, register, refreshLoadedMobs);
    }

    /**
     * Full authenticated ingestion including optional 17-joint canonical bind-model
     * coordinates validated against server EntityType dimensions and armature build.
     */
    public static synchronized Outcome process(
            UUID operator,
            String fingerprint,
            Set<ResourceLocation> inspected,
            Set<ResourceLocation> vanilla,
            Set<ResourceLocation> extended,
            Set<ResourceLocation> spider,
            Map<ResourceLocation, HumanoidJointPositions> skeletons,
            Function<ResourceLocation, float[]> entityDimensions,
            BiPredicate<ResourceLocation, HumanoidJointPositions> validateArmature,
            Predicate<ResourceLocation> validEntity,
            BiPredicate<ResourceLocation, RendererDiscoveryRuntime.Kind> register,
            Function<Set<ResourceLocation>, RendererDiscoveryRuntime.LiveRefresh> refreshLoadedMobs) {
        return process(operator, fingerprint, inspected, vanilla, extended, spider,
                skeletons, entityDimensions, validateArmature, id -> false,
                validEntity, register, refreshLoadedMobs);
    }

    /**
     * M-24-aware ingestion overload: {@code hasPendingUpdate} prevents deferred
     * combat updates from being treated as settled or skipped by no-op caching.
     */
    public static synchronized Outcome process(
            UUID operator,
            String fingerprint,
            Set<ResourceLocation> inspected,
            Set<ResourceLocation> vanilla,
            Set<ResourceLocation> extended,
            Set<ResourceLocation> spider,
            Map<ResourceLocation, HumanoidJointPositions> skeletons,
            Function<ResourceLocation, float[]> entityDimensions,
            BiPredicate<ResourceLocation, HumanoidJointPositions> validateArmature,
            Predicate<ResourceLocation> hasPendingUpdate,
            Predicate<ResourceLocation> validEntity,
            BiPredicate<ResourceLocation, RendererDiscoveryRuntime.Kind> register,
            Function<Set<ResourceLocation>, RendererDiscoveryRuntime.LiveRefresh> refreshLoadedMobs) {
        Predicate<ResourceLocation> pendingCheck = hasPendingUpdate == null ? id -> false : hasPendingUpdate;
        long bootstrapGeneration = RendererDiscoveryStore.bootstrapGeneration();
        long currentRegistryGeneration = registryGeneration.get();
        if (lastBootstrapGeneration != bootstrapGeneration
                || lastRegistryGeneration != currentRegistryGeneration) {
            forgetLastSuccess();
            lastBootstrapGeneration = bootstrapGeneration;
            lastRegistryGeneration = currentRegistryGeneration;
        }
        RendererDiscoveryShared.ValidationError error = RendererDiscoveryShared.validateReport(
                fingerprint, inspected, vanilla, extended, spider);
        if (error != RendererDiscoveryShared.ValidationError.NONE) {
            return new Outcome(error, null, null, null, null);
        }

        Set<ResourceLocation> validInspected = new HashSet<>();
        for (ResourceLocation id : inspected) {
            if (validEntity.test(id)) validInspected.add(id);
        }
        Set<ResourceLocation> validVanilla = validSubset(vanilla, validInspected);
        Set<ResourceLocation> validExtended = validSubset(extended, validInspected);
        Set<ResourceLocation> validSpider = validSubset(spider, validInspected);

        Map<ResourceLocation, HumanoidJointPositions> validSkeletons = new java.util.HashMap<>();
        Map<ResourceLocation, String> rejectedSkeletons = new TreeMap<>();
        if (skeletons != null && !skeletons.isEmpty()) {
            if (skeletons.size() > RendererDiscoveryUpload.MAX_SKELETONS_PER_REPORT) {
                LOGGER.warn("EFPI rejected renderer discovery report: too many skeleton entries ({})",
                        skeletons.size());
                return new Outcome(RendererDiscoveryShared.ValidationError.INVALID_SKELETON, null, null, null, null);
            }
            for (Map.Entry<ResourceLocation, HumanoidJointPositions> entry : skeletons.entrySet()) {
                ResourceLocation id = entry.getKey();
                HumanoidJointPositions pos = entry.getValue();
                if (id == null || pos == null) {
                    LOGGER.warn("EFPI rejected renderer discovery report: null skeleton entry");
                    return new Outcome(RendererDiscoveryShared.ValidationError.INVALID_SKELETON, null, null, null, null);
                }
                if (!extended.contains(id)) {
                    LOGGER.warn("EFPI rejected renderer discovery report: skeleton {} is not in extendedHumanoid", id);
                    return new Outcome(RendererDiscoveryShared.ValidationError.INCONSISTENT, null, null, null, null);
                }
                if (!validExtended.contains(id)) {
                    continue;
                }
                // FIX.1: Per-EntityType validation failures exclude ONLY this EntityType
                // (removed from validExtended, retained in validInspected so conflicts
                // and rescans fail closed and drop any old approved skeleton).
                float[] dims = entityDimensions == null ? null : entityDimensions.apply(id);
                if (dims == null || dims.length != 2) {
                    String reason = "missing server dimensions";
                    LOGGER.warn("EFPI withheld {} from renderer discovery: {}", id, reason);
                    rejectedSkeletons.put(id, reason);
                    validExtended.remove(id);
                    continue;
                }
                String dimError = pos.validateForEntity(dims[0], dims[1]);
                if (dimError != null) {
                    LOGGER.warn("EFPI withheld {} from renderer discovery: {}", id, dimError);
                    rejectedSkeletons.put(id, dimError);
                    validExtended.remove(id);
                    continue;
                }
                if (validateArmature == null || !validateArmature.test(id, pos)) {
                    String reason = "server armature validation failed";
                    LOGGER.warn("EFPI withheld {} from renderer discovery: {}", id, reason);
                    rejectedSkeletons.put(id, reason);
                    validExtended.remove(id);
                    continue;
                }
                validSkeletons.put(id, pos);
            }
        }

        RendererDiscoveryStore.ActiveTargets previous = RendererDiscoveryStore.pendingTargets();
        Map<ResourceLocation, HumanoidJointPositions> previousSkeletons = RendererDiscoveryStore.approvedSkeletons();
        Set<ResourceLocation> previousConflicts = RendererDiscoveryStore.conflicts();
        Set<ResourceLocation> previousSkelConflicts = RendererDiscoveryStore.skeletonConflicts();
        RendererDiscoveryStore.UpdateResult report = RendererDiscoveryStore.acceptOperatorReport(
                operator, fingerprint, validInspected, validVanilla, validExtended, validSpider, validSkeletons);
        if (!report.accepted()) {
            return new Outcome(RendererDiscoveryShared.ValidationError.NONE, report, null, null, null);
        }

        RendererDiscoveryStore.ActiveTargets current = RendererDiscoveryStore.pendingTargets();
        Map<ResourceLocation, HumanoidJointPositions> currentSkeletons = RendererDiscoveryStore.approvedSkeletons();
        Set<ResourceLocation> newConflicts = new HashSet<>(RendererDiscoveryStore.conflicts());
        newConflicts.removeAll(previousConflicts);
        Set<ResourceLocation> newSkelConflicts = new HashSet<>(RendererDiscoveryStore.skeletonConflicts());
        newSkelConflicts.removeAll(previousSkelConflicts);
        if (!newSkelConflicts.isEmpty()) {
            LOGGER.warn("EFPI detected conflicting or missing synced skeletons for {}; custom armatures withheld: {}",
                    newSkelConflicts.size(), newSkelConflicts);
        }
        boolean anyPending = current.extendedHumanoid().stream().anyMatch(pendingCheck);
        if (!retryRequired && !anyPending && lastVerified != null && previous.equals(current)
                && lastVerified.equals(current)
                && previousSkeletons.equals(currentSkeletons)
                && lastVerifiedSkeletons.equals(currentSkeletons)) {
            return new Outcome(RendererDiscoveryShared.ValidationError.NONE, report,
                    new RendererDiscoveryRuntime.ActivationUpdate(lastReady, 0, 0, 0),
                    new RendererDiscoveryRuntime.LiveRefresh(0, 0),
                    RendererDiscoveryShared.changeNotice(0, 0, 0, newConflicts.size(), 0, 0),
                    rejectedSkeletons);
        }

        boolean canReuse = lastVerified != null && !retryRequired;
        RendererDiscoveryStore.ActiveTargets trustedBefore = lastVerified;
        Map<ResourceLocation, HumanoidJointPositions> skelBefore = lastVerifiedSkeletons;
        RendererDiscoveryRuntime.ActivationUpdate activation =
                RendererDiscoveryRuntime.activateTrackingChanges(previous, current, (id, kind) -> {
                    boolean skeletonChanged = kind == RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID
                            && (!java.util.Objects.equals(skelBefore.get(id), currentSkeletons.get(id))
                                || pendingCheck.test(id));
                    return (canReuse && !skeletonChanged
                            && RendererDiscoveryRuntime.contains(trustedBefore, id, kind))
                            || safelyRegister(register, id, kind);
                });

        Set<ResourceLocation> refreshTypes;
        if (lastVerified == null || retryRequired) {
            refreshTypes = RendererDiscoveryRuntime.newlyApprovedTypes(
                    RendererDiscoveryStore.ActiveTargets.empty(), current);
        } else {
            refreshTypes = new HashSet<>(RendererDiscoveryRuntime.newlyApprovedTypes(previous, current));
            for (ResourceLocation id : current.extendedHumanoid()) {
                if (!java.util.Objects.equals(previousSkeletons.get(id), currentSkeletons.get(id))
                        || pendingCheck.test(id)) {
                    refreshTypes.add(id);
                }
            }
        }
        RendererDiscoveryRuntime.LiveRefresh refresh = refreshTypes.isEmpty()
                ? new RendererDiscoveryRuntime.LiveRefresh(0, 0)
                : safelyRefresh(refreshLoadedMobs, refreshTypes);
        // M-24: never record a combat-deferred update as applied/settled.
        boolean stillPending = current.extendedHumanoid().stream().anyMatch(pendingCheck);
        Map<ResourceLocation, HumanoidJointPositions> appliedSkeletons = new java.util.HashMap<>(currentSkeletons);
        if (stillPending) {
            for (ResourceLocation id : current.extendedHumanoid()) {
                if (pendingCheck.test(id)) {
                    appliedSkeletons.remove(id);
                }
            }
        }
        retryRequired = activation.skipped() > 0 || refresh.failed() > 0 || stillPending;
        lastVerified = current;
        lastVerifiedSkeletons = Map.copyOf(appliedSkeletons);
        lastReady = activation.ready();
        RendererDiscoveryShared.OperatorNotice notice = RendererDiscoveryShared.changeNotice(
                activation.newlyReady(), RendererDiscoveryRuntime.withdrawnTargets(previous, current),
                refresh.updated(), newConflicts.size(), activation.newlySkipped(), refresh.failed());
        return new Outcome(RendererDiscoveryShared.ValidationError.NONE, report, activation, refresh, notice,
                rejectedSkeletons);
    }

    public record Revoked(RendererDiscoveryStore.Revocation status,
                          RendererDiscoveryRuntime.ActivationUpdate activation,
                          RendererDiscoveryRuntime.LiveRefresh refresh) {}

    /** Admin-only caller. Re-evaluate the current providers and loaded mobs after durable removal. */
    public static synchronized Revoked revoke(String reportKey,
            RendererDiscoverySessions sessions, RendererDiscoveryUpload.Assembler<?> uploads,
            BiPredicate<ResourceLocation, RendererDiscoveryRuntime.Kind> register,
            Function<Set<ResourceLocation>, RendererDiscoveryRuntime.LiveRefresh> refreshLoadedMobs) {
        var previous = RendererDiscoveryStore.pendingTargets();
        var status = RendererDiscoveryStore.revokeReport(reportKey);
        if (status != RendererDiscoveryStore.Revocation.REMOVED) return new Revoked(status, null, null);
        // Only the canonical operator-key format carries an authenticated UUID.
        // Legacy environment-only keys have no author identity.
        if (reportKey.matches("[0-9a-f]{64}@[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            UUID operator = UUID.fromString(reportKey.substring(65));
            sessions.cancel(operator);
            uploads.clear(operator);
        }
        forgetLastSuccess();
        var current = RendererDiscoveryStore.pendingTargets();
        var activation = RendererDiscoveryRuntime.activateTrackingChanges(previous, current,
                (id, kind) -> safelyRegister(register, id, kind));
        var refreshTypes = RendererDiscoveryRuntime.newlyApprovedTypes(
                RendererDiscoveryStore.ActiveTargets.empty(), current);
        var refresh = refreshTypes.isEmpty() ? new RendererDiscoveryRuntime.LiveRefresh(0, 0)
                : safelyRefresh(refreshLoadedMobs, refreshTypes);
        retryRequired = activation.skipped() > 0 || refresh.failed() > 0;
        lastVerified = current;
        lastVerifiedSkeletons = RendererDiscoveryStore.approvedSkeletons();
        lastReady = activation.ready();
        lastBootstrapGeneration = RendererDiscoveryStore.bootstrapGeneration();
        lastRegistryGeneration = registryGeneration.get();
        return new Revoked(status, activation, refresh);
    }

    private static boolean safelyRegister(
            BiPredicate<ResourceLocation, RendererDiscoveryRuntime.Kind> register,
            ResourceLocation id, RendererDiscoveryRuntime.Kind kind) {
        try {
            return register.test(id, kind);
        } catch (RuntimeException exception) {
            LOGGER.warn("EFPI failed to register trusted renderer compatibility for {} ({})", id, kind, exception);
            return false;
        }
    }

    private static RendererDiscoveryRuntime.LiveRefresh safelyRefresh(
            Function<Set<ResourceLocation>, RendererDiscoveryRuntime.LiveRefresh> refresh,
            Set<ResourceLocation> affected) {
        try {
            RendererDiscoveryRuntime.LiveRefresh result = refresh.apply(affected);
            if (result == null) throw new IllegalStateException("Live compatibility refresh returned no result");
            return result;
        } catch (RuntimeException exception) {
            LOGGER.warn("EFPI could not complete the existing-mob compatibility refresh", exception);
            return new RendererDiscoveryRuntime.LiveRefresh(0, 1);
        }
    }

    private static Set<ResourceLocation> validSubset(
            Set<ResourceLocation> candidates, Set<ResourceLocation> inspected) {
        Set<ResourceLocation> result = new HashSet<>(candidates);
        result.retainAll(inspected);
        return result;
    }

    /** Read-only, conflict-aware diagnosis of the currently accepted OP scan. */
    public static Map<String, String> diagnosticSnapshot(Set<ResourceLocation> recentlyInspected) {
        RendererDiscoveryStore.ActiveTargets approved = RendererDiscoveryStore.pendingTargets();
        Set<ResourceLocation> conflicts = RendererDiscoveryStore.conflicts();
        Set<ResourceLocation> skeletonConflicts = RendererDiscoveryStore.skeletonConflicts();
        Set<ResourceLocation> keys = new HashSet<>(recentlyInspected);
        keys.addAll(approved.vanillaHumanoid());
        keys.addAll(approved.extendedHumanoid());
        keys.addAll(approved.vanillaSpider());
        keys.addAll(conflicts);
        keys.addAll(skeletonConflicts);
        Map<String, String> summary = new TreeMap<>();
        for (ResourceLocation key : keys) {
            String status = conflicts.contains(key) ? "CONFLICT"
                    : skeletonConflicts.contains(key) ? "SKELETON_CONFLICT"
                    : approved.vanillaHumanoid().contains(key) ? "verified:vanilla_humanoid"
                    : approved.extendedHumanoid().contains(key) ? "verified:extended_humanoid"
                    : approved.vanillaSpider().contains(key) ? "verified:spider"
                    : "scanned_not_approved";
            summary.put(key.toString(), status);
        }
        return summary;
    }

    private RendererDiscoveryReportProcessor() { }
}
