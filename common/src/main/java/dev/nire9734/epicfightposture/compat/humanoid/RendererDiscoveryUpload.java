package dev.nire9734.epicfightposture.compat.humanoid;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Loader-independent splitting and reassembly of an operator's renderer
 * discovery report. Minecraft limits a client-to-server custom payload to
 * 32767 bytes, so a large modpack's report is sent as several chunks that
 * share the server-issued nonce. The server only accumulates chunks for a
 * nonce it issued, and validates the reassembled report exactly as before.
 *
 * Generic over the id type so the same logic serves Forge and NeoForge and
 * can be unit-tested without game classes.
 */
public final class RendererDiscoveryUpload {
    /** Legacy report format carrying only entity classifications. */
    public static final int REPORT_FORMAT_V1 = 1;
    /** Report format carrying classifications plus optional 17-joint canonical bind coordinates (unscaled). */
    public static final int REPORT_FORMAT_V2 = 2;
    /** Report format carrying classifications plus 17-joint coordinates and renderer scale (sx, sy, sz). */
    public static final int REPORT_FORMAT_V3 = 3;
    /** Upper bound on chunks per report; also bounds server-side buffering. */
    public static final int MAX_CHUNKS = 64;
    /** Encoded-id and skeleton budget per chunk; leaves headroom for headers under 32767 bytes. */
    public static final int CHUNK_ID_BYTE_BUDGET = 24_000;
    /** Same per-category limit as a complete report. */
    public static final int MAX_IDS_PER_CATEGORY = 8192;
    /** Upper bound on synced 17-joint humanoid skeletons per report. */
    public static final int MAX_SKELETONS_PER_REPORT = 2048;
    // UUID + max fingerprint UTF-8/VarInt + two chunk VarInts + four category counts + optional skeleton version/count.
    public static final int MAX_CHUNK_FRAME_BYTES = CHUNK_ID_BYTE_BUDGET + 16 + 194 + 2 * 5 + 4 * 5 + 2 * 5;

    /** Reject before list allocation; each valid resource id needs at least two wire bytes. */
    public static void requireCategoryBudget(int count, int remainingBytes, int remainingBudget) {
        if (count < 0 || count > MAX_IDS_PER_CATEGORY || count * 2L > remainingBytes
                || count * 2L > remainingBudget) throw new IllegalArgumentException("Invalid renderer report category budget");
    }

    /** Reject before map allocation; each skeleton entry requires id (>=2 bytes) + 51 float32s (204 bytes) [+ 3 scale float32s in v3]. */
    public static void requireSkeletonBudget(int count, int remainingBytes, int remainingBudget) {
        requireSkeletonBudget(count, remainingBytes, remainingBudget, REPORT_FORMAT_V2);
    }

    public static void requireSkeletonBudget(int count, int remainingBytes, int remainingBudget, int formatVersion) {
        int payloadBytes = formatVersion == REPORT_FORMAT_V3
                ? HumanoidJointPositions.ENTRY_WIRE_BYTES_V3
                : HumanoidJointPositions.COORD_WIRE_BYTES;
        long minPerEntry = 2L + payloadBytes;
        if (count < 0 || count > MAX_SKELETONS_PER_REPORT
                || count * minPerEntry > remainingBytes
                || count * minPerEntry > remainingBudget) {
            throw new IllegalArgumentException("Invalid renderer report skeleton budget");
        }
    }

    /** Check aggregate wire cost, including noncanonical input lengths measured by codec. */
    public static int consumeIdBudget(int remaining, int bytes) {
        if (bytes < 0 || bytes > remaining) throw new IllegalArgumentException("Renderer report exceeds ID byte budget");
        return remaining - bytes;
    }

    /** One wire chunk. Index is zero-based; every chunk of a report repeats the count. */
    public record Chunk<T>(int index, int count, List<T> inspected, List<T> vanillaHumanoid,
                           List<T> extendedHumanoid, List<T> vanillaSpider,
                           int formatVersion,
                           Map<T, HumanoidJointPositions> skeletons) {
        public Chunk(int index, int count, List<T> inspected, List<T> vanillaHumanoid,
                     List<T> extendedHumanoid, List<T> vanillaSpider) {
            this(index, count, inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                    REPORT_FORMAT_V1, Map.of());
        }

        public Chunk {
            if (formatVersion != REPORT_FORMAT_V1 && formatVersion != REPORT_FORMAT_V2
                    && formatVersion != REPORT_FORMAT_V3) {
                throw new IllegalArgumentException("Unsupported renderer report format version: " + formatVersion);
            }
            inspected = List.copyOf(inspected);
            vanillaHumanoid = List.copyOf(vanillaHumanoid);
            extendedHumanoid = List.copyOf(extendedHumanoid);
            vanillaSpider = List.copyOf(vanillaSpider);
            skeletons = skeletons == null || skeletons.isEmpty() ? Map.of() : Map.copyOf(skeletons);
        }
    }

    /** A fully reassembled report, ready for RendererDiscoveryReportProcessor. */
    public record Report<T>(String fingerprint, Set<T> inspected, Set<T> vanillaHumanoid,
                            Set<T> extendedHumanoid, Set<T> vanillaSpider,
                            int formatVersion,
                            Map<T, HumanoidJointPositions> skeletons) {
        public Report(String fingerprint, Set<T> inspected, Set<T> vanillaHumanoid,
                      Set<T> extendedHumanoid, Set<T> vanillaSpider) {
            this(fingerprint, inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                    REPORT_FORMAT_V1, Map.of());
        }

        public Report {
            inspected = Set.copyOf(inspected);
            vanillaHumanoid = Set.copyOf(vanillaHumanoid);
            extendedHumanoid = Set.copyOf(extendedHumanoid);
            vanillaSpider = Set.copyOf(vanillaSpider);
            skeletons = skeletons == null || skeletons.isEmpty() ? Map.of() : Map.copyOf(skeletons);
        }
    }

    public enum Status { INCOMPLETE, COMPLETE, REJECTED }

    public record Result<T>(Status status, Report<T> report, String rejection) {
        static <T> Result<T> incomplete() { return new Result<>(Status.INCOMPLETE, null, null); }
        static <T> Result<T> complete(Report<T> report) { return new Result<>(Status.COMPLETE, report, null); }
        static <T> Result<T> rejected(String reason) { return new Result<>(Status.REJECTED, null, reason); }
    }

    /** Wire size of a string written with FriendlyByteBuf#writeUtf: VarInt byte length plus UTF-8 bytes. */
    public static int encodedUtfSize(String value) {
        int bytes = value.getBytes(StandardCharsets.UTF_8).length;
        return varIntSize(bytes) + bytes;
    }

    static int varIntSize(int value) {
        int size = 1;
        while ((value & ~0x7F) != 0) {
            value >>>= 7;
            size++;
        }
        return size;
    }

    /**
     * Splits the four categories into chunks whose encoded ids stay within the
     * byte budget. Ids are sorted for deterministic output. An empty report is
     * still one chunk, so the server always receives a reply.
     *
     * @throws IllegalArgumentException if the report would need more than {@link #MAX_CHUNKS}
     *         chunks or a category exceeds {@link #MAX_IDS_PER_CATEGORY}
     */
    public static <T> List<Chunk<T>> split(Set<T> inspected, Set<T> vanillaHumanoid,
                                           Set<T> extendedHumanoid, Set<T> vanillaSpider,
                                           Function<T, String> toWire, int byteBudget) {
        return split(inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                Map.of(), toWire, byteBudget);
    }

    /**
     * Splits classifications and optional 17-joint canonical bind-model coordinates
     * into bounded chunks sharing a single byte budget.
     */
    public static <T> List<Chunk<T>> split(Set<T> inspected, Set<T> vanillaHumanoid,
                                           Set<T> extendedHumanoid, Set<T> vanillaSpider,
                                           Map<T, HumanoidJointPositions> skeletons,
                                           Function<T, String> toWire, int byteBudget) {
        Map<T, HumanoidJointPositions> safeSkeletons = skeletons == null ? Map.of() : skeletons;
        if (safeSkeletons.size() > MAX_SKELETONS_PER_REPORT) {
            throw new IllegalArgumentException("Too many skeletons in renderer discovery report: "
                    + safeSkeletons.size());
        }
        for (Map.Entry<T, HumanoidJointPositions> entry : safeSkeletons.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("Skeleton entry must not be null");
            }
            if (!extendedHumanoid.contains(entry.getKey())) {
                throw new IllegalArgumentException("Skeleton entry is not in extendedHumanoid: "
                        + toWire.apply(entry.getKey()));
            }
        }
        int formatVersion = safeSkeletons.isEmpty() ? REPORT_FORMAT_V1 : REPORT_FORMAT_V3;

        List<List<T>> categories = List.of(
                sorted(inspected, toWire), sorted(vanillaHumanoid, toWire),
                sorted(extendedHumanoid, toWire), sorted(vanillaSpider, toWire));
        List<T> sortedSkeletonKeys = new ArrayList<>(safeSkeletons.keySet());
        sortedSkeletonKeys.sort(Comparator.comparing(toWire));

        List<ChunkBuilder<T>> chunks = new ArrayList<>();
        ChunkBuilder<T> current = new ChunkBuilder<>();
        int used = 0;
        for (int category = 0; category < categories.size(); category++) {
            for (T id : categories.get(category)) {
                int size = encodedUtfSize(toWire.apply(id));
                if (size > byteBudget) throw new IllegalArgumentException("Single renderer ID exceeds chunk byte budget");
                if (used > 0 && used + size > byteBudget) {
                    chunks.add(current);
                    current = new ChunkBuilder<>();
                    used = 0;
                }
                current.categories.get(category).add(id);
                used += size;
            }
        }
        for (T id : sortedSkeletonKeys) {
            int size = encodedUtfSize(toWire.apply(id)) + HumanoidJointPositions.ENTRY_WIRE_BYTES_V3;
            if (size > byteBudget) {
                throw new IllegalArgumentException("Single skeleton entry exceeds chunk byte budget");
            }
            if (used > 0 && used + size > byteBudget) {
                chunks.add(current);
                current = new ChunkBuilder<>();
                used = 0;
            }
            current.skeletons.put(id, safeSkeletons.get(id));
            used += size;
        }
        chunks.add(current);
        if (chunks.size() > MAX_CHUNKS) {
            throw new IllegalArgumentException("Renderer discovery report needs " + chunks.size()
                    + " chunks; the limit is " + MAX_CHUNKS);
        }

        int count = chunks.size();
        List<Chunk<T>> result = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            ChunkBuilder<T> builder = chunks.get(index);
            result.add(new Chunk<>(index, count,
                    builder.categories.get(0), builder.categories.get(1),
                    builder.categories.get(2), builder.categories.get(3),
                    formatVersion, builder.skeletons));
        }
        return List.copyOf(result);
    }

    private static final class ChunkBuilder<T> {
        final List<List<T>> categories = List.of(
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        final Map<T, HumanoidJointPositions> skeletons = new HashMap<>();
    }

    private static <T> List<T> sorted(Set<T> ids, Function<T, String> toWire) {
        if (ids.size() > MAX_IDS_PER_CATEGORY) {
            throw new IllegalArgumentException("Too many entity ids in a renderer discovery category: "
                    + ids.size());
        }
        List<T> list = new ArrayList<>(ids);
        list.sort(Comparator.comparing(toWire));
        return list;
    }

    /**
     * Server-side reassembly. One in-flight report per operator; a chunk for a
     * new nonce replaces the old buffer. The caller must check that the nonce
     * is the one it issued before calling {@link #accept}.
     */
    public static final class Assembler<T> {
        private final Map<UUID, Pending<T>> pending = new HashMap<>();

        public synchronized Result<T> accept(UUID operator, UUID nonce, String fingerprint,
                                             int index, int count, Collection<T> inspected,
                                             Collection<T> vanillaHumanoid,
                                             Collection<T> extendedHumanoid,
                                             Collection<T> vanillaSpider) {
            return accept(operator, nonce, fingerprint, index, count,
                    inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                    REPORT_FORMAT_V1, Map.of());
        }

        public synchronized Result<T> accept(UUID operator, UUID nonce, String fingerprint,
                                             int index, int count, Collection<T> inspected,
                                             Collection<T> vanillaHumanoid,
                                             Collection<T> extendedHumanoid,
                                             Collection<T> vanillaSpider,
                                             int formatVersion,
                                             Map<T, HumanoidJointPositions> skeletons) {
            if (operator == null || nonce == null || fingerprint == null) {
                pending.remove(operator);
                return Result.rejected("missing header");
            }
            if (formatVersion != REPORT_FORMAT_V1 && formatVersion != REPORT_FORMAT_V2
                    && formatVersion != REPORT_FORMAT_V3) {
                pending.remove(operator);
                return Result.rejected("unsupported format version " + formatVersion);
            }
            if (count < 1 || count > MAX_CHUNKS || index < 0 || index >= count) {
                pending.remove(operator);
                return Result.rejected("invalid chunk " + index + "/" + count);
            }

            Pending<T> report = pending.get(operator);
            if (report == null || !report.nonce.equals(nonce)) {
                report = new Pending<>(nonce, fingerprint, count, formatVersion);
                pending.put(operator, report);
            } else if (report.count != count || !report.fingerprint.equals(fingerprint)
                    || report.formatVersion != formatVersion) {
                pending.remove(operator);
                return Result.rejected("inconsistent chunk header");
            }
            if (!report.received.add(index)) {
                pending.remove(operator);
                return Result.rejected("duplicate chunk " + index);
            }

            report.inspected.addAll(inspected);
            report.vanillaHumanoid.addAll(vanillaHumanoid);
            report.extendedHumanoid.addAll(extendedHumanoid);
            report.vanillaSpider.addAll(vanillaSpider);
            if (report.inspected.size() > MAX_IDS_PER_CATEGORY
                    || report.vanillaHumanoid.size() > MAX_IDS_PER_CATEGORY
                    || report.extendedHumanoid.size() > MAX_IDS_PER_CATEGORY
                    || report.vanillaSpider.size() > MAX_IDS_PER_CATEGORY) {
                pending.remove(operator);
                return Result.rejected("too many entity ids");
            }

            if (skeletons != null && !skeletons.isEmpty()) {
                if (formatVersion != REPORT_FORMAT_V2 && formatVersion != REPORT_FORMAT_V3) {
                    pending.remove(operator);
                    return Result.rejected("unexpected skeletons in v1 report");
                }
                for (Map.Entry<T, HumanoidJointPositions> entry : skeletons.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) {
                        pending.remove(operator);
                        return Result.rejected("null skeleton entry");
                    }
                    if (report.skeletons.putIfAbsent(entry.getKey(), entry.getValue()) != null) {
                        pending.remove(operator);
                        return Result.rejected("duplicate skeleton entry");
                    }
                }
                if (report.skeletons.size() > MAX_SKELETONS_PER_REPORT) {
                    pending.remove(operator);
                    return Result.rejected("too many skeletons");
                }
            }

            if (report.received.size() < report.count) {
                return Result.incomplete();
            }
            pending.remove(operator);
            for (T id : report.skeletons.keySet()) {
                if (!report.extendedHumanoid.contains(id)) {
                    return Result.rejected("skeleton entry not in extendedHumanoid");
                }
            }
            return Result.complete(new Report<>(report.fingerprint, report.inspected,
                    report.vanillaHumanoid, report.extendedHumanoid, report.vanillaSpider,
                    report.formatVersion, report.skeletons));
        }

        public synchronized void clear(UUID operator) {
            pending.remove(operator);
        }

        synchronized boolean hasPending(UUID operator) {
            return pending.containsKey(operator);
        }
    }

    private static final class Pending<T> {
        final UUID nonce;
        final String fingerprint;
        final int count;
        final int formatVersion;
        final Set<Integer> received = new HashSet<>();
        final Set<T> inspected = new HashSet<>();
        final Set<T> vanillaHumanoid = new HashSet<>();
        final Set<T> extendedHumanoid = new HashSet<>();
        final Set<T> vanillaSpider = new HashSet<>();
        final Map<T, HumanoidJointPositions> skeletons = new HashMap<>();

        Pending(UUID nonce, String fingerprint, int count, int formatVersion) {
            this.nonce = nonce;
            this.fingerprint = fingerprint;
            this.count = count;
            this.formatVersion = formatVersion;
        }
    }

    private RendererDiscoveryUpload() {
    }
}
