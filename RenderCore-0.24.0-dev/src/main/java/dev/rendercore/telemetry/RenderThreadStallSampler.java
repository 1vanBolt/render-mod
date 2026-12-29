package dev.rendercore.telemetry;

import dev.rendercore.RenderCore;
import dev.rendercore.logging.RenderCoreLog;

import java.util.Locale;

/**
 * Samples the render thread from a daemon watchdog while frame callbacks stop arriving.
 * This is diagnostic-only: it never touches Minecraft state or OpenGL from the watchdog thread.
 */
public final class RenderThreadStallSampler {
    private static final long POLL_INTERVAL_MILLIS = 100L;
    private static final long STALL_THRESHOLD_NANOS = 350_000_000L;
    private static final long SAMPLE_INTERVAL_NANOS = 500_000_000L;
    // Cover a full ~12-second freeze, rather than stopping halfway through the gaps seen in runtime logs.
    private static final int MAX_SAMPLES_PER_STALL = 24;
    private static final int MAX_STACK_FRAMES = 32;

    private static volatile Thread renderThread;
    private static volatile long lastFrameStartNanos;
    private static volatile boolean running;
    private static Thread watchdogThread;

    private RenderThreadStallSampler() {
    }

    /** Starts one daemon watchdog. Safe to call more than once. */
    public static synchronized void start() {
        if (running) return;
        running = true;
        watchdogThread = new Thread(RenderThreadStallSampler::watch, "RenderCore-StallWatchdog");
        watchdogThread.setDaemon(true);
        watchdogThread.start();
        RenderCoreLog.info("Render-thread stall sampler started | threshold=350ms | interval=500ms | maxSamples=24");
    }

    /** Called at the very beginning of each RenderFrameEvent.Pre callback. */
    public static void onFrameStart(Thread thread, long nowNanos) {
        renderThread = thread;
        lastFrameStartNanos = nowNanos;
    }

    /** Stops the daemon before Minecraft destroys the client renderer. */
    public static synchronized void stop() {
        running = false;
        if (watchdogThread != null) {
            watchdogThread.interrupt();
            watchdogThread = null;
        }
        renderThread = null;
        lastFrameStartNanos = 0L;
    }

    private static void watch() {
        long observedHeartbeat = 0L;
        long nextSampleNanos = 0L;
        int samplesForStall = 0;

        while (running) {
            try {
                Thread target = renderThread;
                long heartbeat = lastFrameStartNanos;
                long now = System.nanoTime();

                if (target != null && heartbeat != 0L) {
                    if (heartbeat != observedHeartbeat) {
                        observedHeartbeat = heartbeat;
                        samplesForStall = 0;
                        nextSampleNanos = 0L;
                    }

                    long stalledNanos = now - heartbeat;
                    if (stalledNanos >= STALL_THRESHOLD_NANOS
                            && samplesForStall < MAX_SAMPLES_PER_STALL
                            && (nextSampleNanos == 0L || now >= nextSampleNanos)) {
                        String sample = formatSample(target, stalledNanos, samplesForStall + 1);
                        RenderCore.LOGGER.warn("{}", sample);
                        RenderCoreLog.warn(sample);
                        samplesForStall++;
                        nextSampleNanos = now + SAMPLE_INTERVAL_NANOS;
                    }
                }

                Thread.sleep(POLL_INTERVAL_MILLIS);
            } catch (InterruptedException interrupted) {
                if (!running) return;
            } catch (RuntimeException exception) {
                RenderCoreLog.error("Render-thread stall sampler failed", exception);
            }
        }
    }

    static String formatSample(Thread target, long stalledNanos, int sampleIndex) {
        StackTraceElement[] stack = target.getStackTrace();
        StringBuilder message = new StringBuilder(1024);
        message.append(String.format(Locale.ROOT,
                "RenderThreadStallSample | stalled=%.1fms | sample=%d/%d | state=%s | thread=%s",
                stalledNanos / 1_000_000.0, sampleIndex, MAX_SAMPLES_PER_STALL,
                target.getState(), target.getName()));

        int count = Math.min(stack.length, MAX_STACK_FRAMES);
        for (int i = 0; i < count; i++) {
            message.append(System.lineSeparator()).append("  at ").append(stack[i]);
        }
        if (stack.length == 0) {
            message.append(System.lineSeparator()).append("  <no stack frames available>");
        } else if (stack.length > count) {
            message.append(System.lineSeparator()).append("  ... ")
                    .append(stack.length - count).append(" more frame(s)");
        }
        return message.toString();
    }
}