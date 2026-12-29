package dev.rendercore.client;

import dev.rendercore.RenderCore;
import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.config.UpscalerMode;
import dev.rendercore.telemetry.FrameLedger;
import dev.rendercore.telemetry.RenderThreadStallSampler;
import dev.rendercore.temporal.TemporalInputMonitor;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import dev.rendercore.engine.GpuPassTimer;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.Locale;

/** Live client-side diagnostics and safe render-target capability probing. */
public final class RenderCoreClientEvents {
    private static final RenderCoreConfig CONFIG = RenderCoreConfig.get();
    private static final FrameLedger LEDGER = new FrameLedger(1200);
    private static final RenderTargetProbe TARGET_PROBE = new RenderTargetProbe();
    private static final long LOG_INTERVAL_NANOS = 5_000_000_000L;

    private static long previousFrameStartNanos;
    private static long nextLogNanos;
    private static long nextGpuLogNanos;
    private static boolean previousGpuTimingEnabled;

    private RenderCoreClientEvents() {
    }

    /** Measures the normal Minecraft/OpenGL frame loop and services the optional target probe. */
    public static void onFramePre(RenderFrameEvent.Pre event) {
        RenderThreadStallSampler.onFrameStart(Thread.currentThread(), System.nanoTime());
        Minecraft minecraft = Minecraft.getInstance();
        // The old capability probe is only useful while the live scaler is not owning the world target.
        boolean probeAllowed = CONFIG.isEnabled() && CONFIG.isRenderTargetProbe()
                && !CONFIG.isTemporalReconstructionEnabled()
                && (CONFIG.getRenderScale() >= 100 || CONFIG.getUpscalerMode() == UpscalerMode.NATIVE);
        TARGET_PROBE.tick(minecraft, probeAllowed, CONFIG.getRenderScale());
        GpuPassTimer.poll();
        TemporalInputMonitor.tick(System.nanoTime());

        boolean gpuTimingEnabled = CONFIG.isEnabled() && CONFIG.isGpuPassTiming();
        if (gpuTimingEnabled && !previousGpuTimingEnabled) GpuPassTimer.resetStats();
        previousGpuTimingEnabled = gpuTimingEnabled;

        long gpuNow = System.nanoTime();
        if (gpuTimingEnabled) {
            if (nextGpuLogNanos == 0L || gpuNow >= nextGpuLogNanos) {
                RenderCoreLog.info("GpuPassTiming | " + GpuPassTimer.formatLogSummary());
                nextGpuLogNanos = gpuNow + LOG_INTERVAL_NANOS;
            }
        } else {
            nextGpuLogNanos = 0L;
        }

        boolean enabled = CONFIG.isEnabled();
        boolean collect = enabled && (CONFIG.isFrameLedger() || CONFIG.isTelemetryOverlay());
        if (!collect) {
            if (previousFrameStartNanos != 0L) LEDGER.clear();
            previousFrameStartNanos = 0L;
            nextLogNanos = 0L;
            return;
        }

        long now = System.nanoTime();
        if (previousFrameStartNanos != 0L) {
            long frameGapNanos = now - previousFrameStartNanos;
            LEDGER.recordFrameNanos(frameGapNanos);
            if (frameGapNanos >= 250_000_000L) {
                logFrameLoopGap(minecraft, frameGapNanos);
            }
        }
        previousFrameStartNanos = now;

        if (CONFIG.isFrameLedger() && (nextLogNanos == 0L || now >= nextLogNanos)) {
            FrameLedger.Snapshot snapshot = LEDGER.snapshot();
            if (snapshot.samples() >= 30) {
                String frameLedgerSummary = String.format(Locale.ROOT,
                        "FrameLedger | avg %.1f FPS (%.2f ms) | p95 %.2f ms | p99 %.2f ms | 1%% low %.1f FPS | max %.2f ms | n=%d",
                        snapshot.averageFps(), snapshot.averageMs(), snapshot.p95Ms(),
                        snapshot.p99Ms(), snapshot.onePercentLowFps(), snapshot.maxMs(), snapshot.samples());
                RenderCore.LOGGER.info("{}", frameLedgerSummary);
                RenderCoreLog.info(String.format(Locale.ROOT,
                        "FrameLedger | now %.1f FPS (%.2f ms) | recent60 avg %.1f FPS (p95 %.2f ms) | rolling avg %.1f FPS (%.2f ms) | p95 %.2f ms | p99 %.2f ms | 1%% low %.1f FPS | max %.2f ms | samples=%d | window=%.1fs",
                        snapshot.currentFps(), snapshot.currentMs(), snapshot.recentFps(), snapshot.recentP95Ms(),
                        snapshot.averageFps(), snapshot.averageMs(), snapshot.p95Ms(), snapshot.p99Ms(),
                        snapshot.onePercentLowFps(), snapshot.maxMs(), snapshot.samples(), snapshot.windowSeconds()));
            } else {
                RenderCore.LOGGER.info("FrameLedger collecting samples ({}/30)...", snapshot.samples());
                RenderCoreLog.debug("FrameLedger collecting samples (" + snapshot.samples() + "/30).", CONFIG.isVerboseDiagnostics());
            }
            nextLogNanos = now + LOG_INTERVAL_NANOS;
        }
    }

    /** Logs unusually long gaps between consecutive RenderFrameEvent.Pre callbacks. */
    private static void logFrameLoopGap(Minecraft minecraft, long gapNanos) {
        String level = minecraft.level == null
                ? "none"
                : minecraft.level.dimension().location().toString();
        String screen = minecraft.screen == null
                ? "none"
                : minecraft.screen.getClass().getName();
        String playerPosition = minecraft.player == null
                ? "none"
                : minecraft.player.blockPosition().toShortString();
        String message = String.format(Locale.ROOT,
                "FrameLoopGap | gap=%.2fms | level=%s | screen=%s | player=%s | renderScale=%d%% | temporal=%s",
                gapNanos / 1_000_000.0, level, screen, playerPosition,
                CONFIG.getRenderScale(), CONFIG.isTemporalReconstructionEnabled());
        RenderCore.LOGGER.warn("{}", message);
        RenderCoreLog.warn(message);
    }

    /** Captures camera, matrix and render-target handles at the end of the world render. */
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        TemporalInputMonitor.onRenderLevelStage(event);
    }

    /** Draws the optional overlay at the configured anchor, after clamping it to the visible GUI area. */
    public static void onGuiPost(RenderGuiEvent.Post event) {
        if (!CONFIG.isEnabled() || !CONFIG.isTelemetryOverlay()) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.screen != null) return;

        FrameLedger.Snapshot snapshot = LEDGER.snapshot();
        GuiGraphics graphics = event.getGuiGraphics();
        java.util.ArrayList<String> lineList = new java.util.ArrayList<>();
        if (snapshot.samples() < 2) {
            lineList.add("RenderCore | collecting...");
        } else {
            lineList.add(String.format(Locale.ROOT, "RenderCore  %.0f FPS", snapshot.currentFps()));
            lineList.add(String.format(Locale.ROOT, "Frame %.2f ms  |  avg %.2f ms", snapshot.currentMs(), snapshot.averageMs()));
            lineList.add(String.format(Locale.ROOT, "P95 %.2f ms  |  1%% low %.0f FPS", snapshot.p95Ms(), snapshot.onePercentLowFps()));
        }
        if (CONFIG.isGpuPassTiming()) lineList.add(GpuPassTimer.overlaySummary());
        if (CONFIG.isTemporalInputDiagnostics() || CONFIG.isTemporalReconstructionEnabled()) {
            lineList.add(TemporalInputMonitor.temporalOverlayLine());
        }
        if (CONFIG.isFrameGenerationDiagnostics()) lineList.add(TemporalInputMonitor.frameGenerationOverlayLine());
        String[] lines = lineList.toArray(String[]::new);

        int width = 0;
        for (String line : lines) width = Math.max(width, minecraft.font.width(line));
        int lineHeight = 10;
        int padding = 5;
        int boxWidth = width + padding * 2;
        int boxHeight = lines.length * lineHeight + padding * 2;
        int screenWidth = minecraft.getWindow().getGuiScaledWidth();
        int screenHeight = minecraft.getWindow().getGuiScaledHeight();
        OverlayLayout.Position position = OverlayLayout.compute(
                screenWidth, screenHeight, boxWidth, boxHeight, CONFIG.getOverlayAnchor(),
                CONFIG.getOverlayOffsetX(), CONFIG.getOverlayOffsetY());
        int x = position.x();
        int y = position.y();

        graphics.fill(x, y, x + boxWidth, y + boxHeight, 0x990A0A0A);
        for (int i = 0; i < lines.length; i++) {
            int color = i == 0 ? 0xFFFF9A55 : 0xFFE6E6E6;
            graphics.drawString(minecraft.font, lines[i], x + padding, y + padding + i * lineHeight, color, false);
        }
    }

    /** Releases client-owned diagnostic GPU resources before the OpenGL context is destroyed. */
    public static void close() {
        RenderThreadStallSampler.stop();
        TARGET_PROBE.release();
        TemporalInputMonitor.close();
        LEDGER.clear();
        previousFrameStartNanos = 0L;
        nextLogNanos = 0L;
        nextGpuLogNanos = 0L;
        previousGpuTimingEnabled = false;
    }

    public static FrameLedger.Snapshot snapshot() {
        return LEDGER.snapshot();
    }

    public static String renderTargetProbeStatus() {
        return TARGET_PROBE.status();
    }
}
