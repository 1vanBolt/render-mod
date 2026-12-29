package dev.rendercore.engine;

import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.logging.RenderCoreLog;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Non-blocking GPU timings for RenderCore fullscreen passes.
 * Uses GL_TIME_ELAPSED query rings and only reads a query after
 * GL_QUERY_RESULT_AVAILABLE becomes true. No glFinish or blocking readback.
 */
public final class GpuPassTimer {
    private static final int QUERY_RING_SIZE = 6;
    private static final int SAMPLE_CAPACITY = 120;
    private static final EnumMap<Pass, QueryPool> POOLS = new EnumMap<>(Pass.class);
    private static QuerySlot activeSlot;
    private static boolean failed;
    private static long statisticsEpoch;
    private static boolean failureLogged;
    private static boolean initializationLogged;
    private static long skippedExternalQuery;
    private static long skippedFullRing;
    private static String pipelineSignature = "";

    static {
        for (Pass pass : Pass.values()) POOLS.put(pass, new QueryPool());
    }

    private GpuPassTimer() {
    }

    public enum Pass {
        NEAREST("Nearest"),
        BICUBIC("Bicubic"),
        LANCZOS2("Lanczos2"),
        BILINEAR("Bilinear"),
        EASU("EASU"),
        RCAS("RCAS"),
        CAS("CAS"),
        CAMERA_MOTION_VECTORS("CameraVectors"),
        OPTICAL_FLOW("OpticalFlow"),
        TEMPORAL_HISTORY_COPY("HistoryCopy"),
        TEMPORAL_RESOLVE("TemporalResolve");

        private final String label;

        Pass(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public static boolean begin(Pass pass) {
        if (pass == null || failed || activeSlot != null || !RenderCoreConfig.get().isGpuPassTiming()) return false;
        RenderSystem.assertOnRenderThread();
        try {
            if (!initializationLogged) {
                initializationLogged = true;
                RenderCoreLog.info("GPU timer queries armed | GL=" + glGetString(GL_VERSION)
                        + " | renderer=" + glGetString(GL_RENDERER)
                        + " | query-ring=" + QUERY_RING_SIZE + " | sample-window=" + SAMPLE_CAPACITY);
            }
            // Timer queries share a target per OpenGL context. Do not collide with Iris,
            // Sodium, or another mod that may already be timing GL_TIME_ELAPSED.
            if (glGetQueryi(GL_TIME_ELAPSED, GL_CURRENT_QUERY) != 0) {
                skippedExternalQuery++;
                return false;
            }
            QueryPool pool = POOLS.get(pass);
            QuerySlot slot = pool.acquire(statisticsEpoch);
            if (slot == null) {
                skippedFullRing++;
                return false; // All ring slots are still in flight; skip rather than stall.
            }
            glBeginQuery(GL_TIME_ELAPSED, slot.queryId);
            slot.recording = true;
            activeSlot = slot;
            return true;
        } catch (RuntimeException exception) {
            disableAfterFailure("Could not begin GPU timer query", exception);
            return false;
        }
    }

    public static void end() {
        if (activeSlot == null || failed) return;
        RenderSystem.assertOnRenderThread();
        try {
            glEndQuery(GL_TIME_ELAPSED);
            activeSlot.recording = false;
            activeSlot.pending = true;
            activeSlot = null;
        } catch (RuntimeException exception) {
            activeSlot = null;
            disableAfterFailure("Could not end GPU timer query", exception);
        }
    }

    /** Poll completed queries without waiting for the GPU. Safe to call once per frame. */
    public static void poll() {
        if (failed || !hasAllocatedQueries()) return;
        RenderSystem.assertOnRenderThread();
        try {
            for (var entry : POOLS.entrySet()) entry.getValue().poll();
        } catch (RuntimeException exception) {
            disableAfterFailure("Could not read GPU timer query", exception);
        }
    }

    /**
     * Starts a fresh timing epoch when the selected upscaler/sharpening pipeline or its
     * render dimensions change. Old completed/pending pass statistics must not leak into
     * a different A/B run (for example, CAS samples shown after switching to RCAS).
     */
    public static void updatePipeline(String signature) {
        if (!RenderCoreConfig.get().isGpuPassTiming()) return;
        RenderSystem.assertOnRenderThread();
        String next = signature == null ? "unknown" : signature;
        if (!next.equals(pipelineSignature)) {
            pipelineSignature = next;
            resetStats();
            RenderCoreLog.info("GpuPassTiming pipeline changed; statistics reset | pipeline=" + pipelineSignature);
        }
    }

    /** Clears accumulated statistics while preserving in-flight GL query objects. */
    public static void resetStats() {
        RenderSystem.assertOnRenderThread();
        statisticsEpoch++;
        skippedExternalQuery = 0L;
        skippedFullRing = 0L;
        for (QueryPool pool : POOLS.values()) pool.stats.clear();
    }

    public static Snapshot snapshot(Pass pass) {
        QueryPool pool = POOLS.get(pass);
        return pool == null ? Snapshot.EMPTY : pool.stats.snapshot();
    }

    public static String formatLogSummary() {
        StringBuilder result = new StringBuilder();
        for (Pass pass : Pass.values()) {
            Snapshot s = snapshot(pass);
            if (s.samples() == 0) continue;
            if (!result.isEmpty()) result.append(" | ");
            result.append(pass.label()).append(" avg=")
                    .append(String.format(Locale.ROOT, "%.3fms", s.averageMs()))
                    .append(" p95=").append(String.format(Locale.ROOT, "%.3fms", s.p95Ms()))
                    .append(" n=").append(s.samples());
        }
        if (result.isEmpty()) result.append("waiting for completed GPU queries");
        if (!pipelineSignature.isEmpty()) result.append(" | pipeline=").append(pipelineSignature);
        result.append(" | skipped-other-query=").append(skippedExternalQuery)
                .append(" | skipped-ring-full=").append(skippedFullRing);
        return result.toString();
    }

    public static String overlaySummary() {
        Pass newestPass = null;
        Snapshot newest = Snapshot.EMPTY;
        for (Pass pass : Pass.values()) {
            Snapshot s = snapshot(pass);
            if (s.samples() > 0 && s.lastSampleNanos() > newest.lastSampleNanos()) {
                newestPass = pass;
                newest = s;
            }
        }
        if (newestPass == null) return "GPU pass: collecting...";
        return String.format(Locale.ROOT, "GPU %s %.3f ms | avg %.3f ms",
                newestPass.label(), newest.lastMs(), newest.averageMs());
    }

    public static void close() {
        RenderSystem.assertOnRenderThread();
        if (activeSlot != null) {
            try {
                glEndQuery(GL_TIME_ELAPSED);
            } catch (RuntimeException ignored) {
                // The context may already be shutting down.
            }
            activeSlot = null;
        }
        GlResourceCleanup cleanup = new GlResourceCleanup();
        for (QueryPool pool : POOLS.values()) cleanup.attempt(pool::close);
        RuntimeException failure = null;
        try {
            cleanup.finish();
        } catch (RuntimeException exception) {
            failure = exception;
        } finally {
            failed = false;
            failureLogged = false;
            initializationLogged = false;
            skippedExternalQuery = 0L;
            skippedFullRing = 0L;
            pipelineSignature = "";
            statisticsEpoch++;
        }
        if (failure != null) throw failure;
    }

    private static boolean hasAllocatedQueries() {
        for (QueryPool pool : POOLS.values()) if (pool.hasQueries()) return true;
        return false;
    }

    private static void disableAfterFailure(String message, RuntimeException exception) {
        failed = true;
        activeSlot = null;
        GlResourceCleanup cleanup = new GlResourceCleanup();
        for (QueryPool pool : POOLS.values()) cleanup.attempt(pool::close);
        try {
            cleanup.finish();
        } catch (RuntimeException cleanupFailure) {
            if (cleanupFailure != exception) exception.addSuppressed(cleanupFailure);
        }
        if (!failureLogged) {
            failureLogged = true;
            RenderCoreLog.error(message + "; GPU pass timing disabled for this session. Rendering remains enabled.", exception);
        }
    }

    private static final class QueryPool {
        private final QuerySlot[] slots = new QuerySlot[QUERY_RING_SIZE];
        private int cursor;
        private final RollingStats stats = new RollingStats();

        private QuerySlot acquire(long epoch) {
            for (int attempt = 0; attempt < slots.length; attempt++) {
                int index = (cursor + attempt) % slots.length;
                QuerySlot slot = slots[index];
                if (slot == null) {
                    slot = new QuerySlot(glGenQueries());
                    if (slot.queryId == 0) throw new IllegalStateException("OpenGL returned query id 0");
                    slots[index] = slot;
                }
                if (!slot.pending && !slot.recording) {
                    cursor = (index + 1) % slots.length;
                    slot.epoch = epoch;
                    return slot;
                }
            }
            return null;
        }

        private void poll() {
            for (QuerySlot slot : slots) {
                if (slot == null || !slot.pending) continue;
                if (glGetQueryObjecti(slot.queryId, GL_QUERY_RESULT_AVAILABLE) == GL_TRUE) {
                    // This read is non-blocking because availability was checked immediately above.
                    long nanoseconds = glGetQueryObjecti64(slot.queryId, GL_QUERY_RESULT);
                    slot.pending = false;
                    if (slot.epoch == statisticsEpoch) {
                        stats.add(Math.max(0L, nanoseconds) / 1_000_000.0);
                    }
                }
            }
        }

        private boolean hasQueries() {
            for (QuerySlot slot : slots) if (slot != null) return true;
            return false;
        }

        private void close() {
            QuerySlot[] oldSlots = slots.clone();
            Arrays.fill(slots, null);
            cursor = 0;
            stats.clear();
            GlResourceCleanup cleanup = new GlResourceCleanup();
            for (QuerySlot slot : oldSlots) {
                if (slot != null && slot.queryId != 0) cleanup.attempt(() -> glDeleteQueries(slot.queryId));
            }
            cleanup.finish();
        }
    }

    private static final class QuerySlot {
        private final int queryId;
        private boolean pending;
        private boolean recording;
        private long epoch;

        private QuerySlot(int queryId) {
            this.queryId = queryId;
        }
    }

    private static final class RollingStats {
        private final double[] samples = new double[SAMPLE_CAPACITY];
        private int size;
        private int next;
        private double lastMs;
        private long lastSampleNanos;

        private void add(double milliseconds) {
            samples[next] = milliseconds;
            next = (next + 1) % samples.length;
            size = Math.min(size + 1, samples.length);
            lastMs = milliseconds;
            lastSampleNanos = System.nanoTime();
        }

        private Snapshot snapshot() {
            if (size == 0) return Snapshot.EMPTY;
            double[] ordered = Arrays.copyOf(samples, size);
            Arrays.sort(ordered);
            double sum = 0.0;
            for (double value : ordered) sum += value;
            int p95Index = Math.min(size - 1, (int) Math.ceil(size * 0.95) - 1);
            return new Snapshot(lastMs, sum / size, ordered[p95Index], size, lastSampleNanos);
        }

        private void clear() {
            Arrays.fill(samples, 0.0);
            size = next = 0;
            lastMs = 0.0;
            lastSampleNanos = 0L;
        }
    }

    public record Snapshot(double lastMs, double averageMs, double p95Ms, int samples, long lastSampleNanos) {
        private static final Snapshot EMPTY = new Snapshot(0.0, 0.0, 0.0, 0, 0L);
    }
}
