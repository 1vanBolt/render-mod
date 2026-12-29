package dev.rendercore.telemetry;

import java.util.Arrays;

/** Rolling frame-to-frame timing collector. Samples include the render loop and its present/wait interval. */
public final class FrameLedger {
    private final long[] samples;
    private int cursor;
    private int count;

    public FrameLedger(int capacity) {
        if (capacity < 8) throw new IllegalArgumentException("capacity must be >= 8");
        this.samples = new long[capacity];
    }

    public synchronized void clear() {
        Arrays.fill(samples, 0L);
        cursor = 0;
        count = 0;
    }

    public synchronized void recordFrameNanos(long frameNanos) {
        // Drop invalid values and long suspend/minimize gaps; they are not useful frame-time samples.
        if (frameNanos < 1_000_000L || frameNanos > 2_000_000_000L) return;
        samples[cursor] = frameNanos;
        cursor = (cursor + 1) % samples.length;
        count = Math.min(count + 1, samples.length);
    }

    public synchronized Snapshot snapshot() {
        if (count == 0) return new Snapshot(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        long latest = samples[(cursor - 1 + samples.length) % samples.length];
        long[] sorted = new long[count];
        System.arraycopy(samples, 0, sorted, 0, count);
        long total = 0;
        for (long value : sorted) total += value;
        Arrays.sort(sorted);

        int recentCount = Math.min(count, 60);
        long[] recent = new long[recentCount];
        long recentTotal = 0L;
        for (int i = 0; i < recentCount; i++) {
            long value = samples[(cursor - 1 - i + samples.length) % samples.length];
            recent[i] = value;
            recentTotal += value;
        }
        Arrays.sort(recent);

        double averageMs = total / (double) count / 1_000_000.0;
        double recentAverageMs = recentTotal / (double) recentCount / 1_000_000.0;
        double recentP95Ms = percentile(recent, 0.95) / 1_000_000.0;
        double p95Ms = percentile(sorted, 0.95) / 1_000_000.0;
        double p99Ms = percentile(sorted, 0.99) / 1_000_000.0;
        double maxMs = sorted[sorted.length - 1] / 1_000_000.0;
        double currentMs = latest / 1_000_000.0;
        double onePercentLowFps = 1_000.0 / p99Ms;
        double windowSeconds = total / 1_000_000_000.0;
        return new Snapshot(count, currentMs, averageMs, recentAverageMs, recentP95Ms,
                p95Ms, p99Ms, maxMs, onePercentLowFps, windowSeconds);
    }

    private static long percentile(long[] sorted, double p) {
        int index = Math.min(sorted.length - 1, Math.max(0, (int) Math.ceil(p * sorted.length) - 1));
        return sorted[index];
    }

    public record Snapshot(
            int samples,
            double currentMs,
            double averageMs,
            double recentAverageMs,
            double recentP95Ms,
            double p95Ms,
            double p99Ms,
            double maxMs,
            double onePercentLowFps,
            double windowSeconds) {

        public double currentFps() {
            return currentMs > 0.0 ? 1_000.0 / currentMs : 0.0;
        }

        public double averageFps() {
            return averageMs > 0.0 ? 1_000.0 / averageMs : 0.0;
        }

        public double recentFps() {
            return recentAverageMs > 0.0 ? 1_000.0 / recentAverageMs : 0.0;
        }
    }
}
