package dev.nire9734.epicfightposture;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stateful, loader-independent lifecycle observer enforcing
 * {@link MultipartParentPolicy} across consecutive ticks per
 * {@code (levelKey, parentUuid, generation)}.
 *
 * <p>Handles entity ID reuse, dimension/world changes, disconnects, and deaths
 * without ever granting general production permission: callers pass the
 * desired {@link MultipartParentPolicy.AdmissionMode} explicitly.</p>
 */
public final class MultipartParentObserver {
    private record TrackKey(String levelKey, UUID parentUuid) {}

    private record Entry(
            int generation,
            int parentEntityId,
            int consecutiveStableTicks,
            long lastTick,
            MultipartParentPolicy.GenerationSnapshot snapshot,
            MultipartParentPolicy.EligibilityDecision lastDecision
    ) {}

    private final Map<TrackKey, Entry> entries = new ConcurrentHashMap<>();
    private final double maxRelativeOffset;
    private final int minStableTicks;

    public MultipartParentObserver() {
        this(MultipartParentPolicy.DEFAULT_MAX_RELATIVE_OFFSET, MultipartParentPolicy.DEFAULT_MIN_STABLE_TICKS);
    }

    public MultipartParentObserver(double maxRelativeOffset, int minStableTicks) {
        this.maxRelativeOffset = maxRelativeOffset;
        this.minStableTicks = Math.max(1, minStableTicks);
    }

    public MultipartParentPolicy.EligibilityDecision observe(
            MultipartParentPolicy.AdmissionMode mode,
            String levelKey,
            UUID parentUuid,
            MultipartParentPolicy.GenerationSnapshot current,
            boolean externallyOwned,
            boolean generalProdApproved,
            boolean diagnosticOptIn
    ) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(levelKey, "levelKey");
        Objects.requireNonNull(parentUuid, "parentUuid");
        Objects.requireNonNull(current, "current");

        TrackKey key = new TrackKey(levelKey, parentUuid);
        Entry prev = entries.get(key);
        MultipartParentPolicy.GenerationSnapshot prevSnap = null;
        int nextStable = 1;

        if (prev != null
                && prev.generation() == current.generation()
                && prev.parentEntityId() == current.parentEntityId()) {
            prevSnap = prev.snapshot();
            if (current.tick() > prev.lastTick()
                    && prevSnap.sortedPartIds().equals(current.sortedPartIds())) {
                nextStable = prev.consecutiveStableTicks() + 1;
            } else if (current.tick() == prev.lastTick()) {
                nextStable = prev.consecutiveStableTicks();
            }
        }

        MultipartParentPolicy.GenerationSnapshot enriched = new MultipartParentPolicy.GenerationSnapshot(
                current.tick(),
                current.generation(),
                current.parentEntityId(),
                current.parentLiving(),
                current.parentAlive(),
                current.parentRemoved(),
                current.parentX(),
                current.parentY(),
                current.parentZ(),
                nextStable,
                current.parts()
        );

        MultipartParentPolicy.EligibilityDecision decision = MultipartParentPolicy.evaluateParent(
                mode, enriched, prevSnap, externallyOwned, generalProdApproved, diagnosticOptIn,
                maxRelativeOffset, minStableTicks
        );

        boolean terminalOrInvalid = switch (decision) {
            case REJECT_NOT_LIVING, REJECT_EXTERNAL_OWNER, REJECT_PARENT_INACTIVE,
                 REJECT_INVALID_PARENT_POSITION, REJECT_GENERATION_CHANGED,
                 REJECT_NO_PARTS, REJECT_DUPLICATE_PART_ID, REJECT_OWNERSHIP_MISMATCH,
                 REJECT_INVALID_AABB, REJECT_OUT_OF_RANGE_OFFSET, REJECT_TOPOLOGY_CHANGED -> true;
            default -> false;
        };

        if (terminalOrInvalid) {
            entries.put(key, new Entry(current.generation(), current.parentEntityId(), 0, current.tick(), enriched, decision));
        } else {
            entries.put(key, new Entry(current.generation(), current.parentEntityId(), nextStable, current.tick(), enriched, decision));
        }
        return decision;
    }

    public int consecutiveStableTicks(String levelKey, UUID parentUuid) {
        Entry entry = entries.get(new TrackKey(levelKey, parentUuid));
        return entry == null ? 0 : entry.consecutiveStableTicks();
    }

    public void invalidate(String levelKey, UUID parentUuid) {
        if (levelKey == null || parentUuid == null) return;
        entries.remove(new TrackKey(levelKey, parentUuid));
    }

    public void clearLevel(String levelKey) {
        if (levelKey == null) return;
        entries.keySet().removeIf(k -> levelKey.equals(k.levelKey()));
    }

    public void clearAll() {
        entries.clear();
    }

    public int trackedCount() {
        return entries.size();
    }
}
