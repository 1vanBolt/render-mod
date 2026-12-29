package dev.rendercore.temporal;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.engine.GlResourceCleanup;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.Locale;

/**
 * Captures world-render metadata and supplies camera matrices plus GPU color/depth
 * history to RenderCore's active camera-reprojection temporal compositor. It does
 * not inject jitter or manufacture native per-object motion vectors.
 */
public final class TemporalInputMonitor {
    private static final TemporalFrameTracker TRACKER = new TemporalFrameTracker();
    private static final long LOG_INTERVAL_NANOS = 5_000_000_000L;
    private static long nextLogNanos;
    private static boolean wasTemporalEnabled;
    private static boolean wasFrameGenEnabled;
    private static boolean wasHistoryCaptureEnabled;
    private static boolean wasTemporalReconstructionEnabled;
    private static String renderer = "unknown";
    private static String graphicsApi = "unknown";
    private static boolean graphicsInfoLogged;
    private static boolean capabilityReportLogged;
    private static String lastMissedCaptureStatus = "";

    private TemporalInputMonitor() { }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        RenderCoreConfig config = RenderCoreConfig.get();
        if (!config.isEnabled() || (!config.isTemporalInputDiagnostics()
                && !config.isFrameGenerationDiagnostics() && !config.isTemporalColorHistoryCapture()
                && !config.isTemporalReconstructionEnabled())) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        RenderTarget target = minecraft.getMainRenderTarget();
        Camera camera = event.getCamera();
        if (target == null || camera == null || target.width <= 0 || target.height <= 0) return;

        Vec3 position = camera.getPosition();
        float yaw = camera.getYRot();
        float pitch = camera.getXRot();
        if (position == null || !Double.isFinite(position.x) || !Double.isFinite(position.y)
                || !Double.isFinite(position.z) || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            RenderCoreLog.debug("Temporal input sample skipped: non-finite camera state.", true);
            return;
        }
        float[] modelView = new float[16];
        float[] projection = new float[16];
        event.getModelViewMatrix().get(modelView);
        event.getProjectionMatrix().get(projection);

        TemporalFrameTracker.FrameSample sample = new TemporalFrameTracker.FrameSample(
                System.nanoTime(), target.width, target.height,
                minecraft.level.dimension().location().toString(),
                position.x, position.y, position.z,
                yaw, pitch,
                safeTextureId(target, true), safeTextureId(target, false),
                event.getRenderTick(),
                TemporalFrameTracker.matrixHash(modelView),
                TemporalFrameTracker.matrixHash(projection),
                modelView, projection);
        TRACKER.record(sample);
        TemporalFrameTracker.Snapshot snapshot = TRACKER.snapshot();
        if (snapshot.consecutiveFrames() == 1 && snapshot.resetReason().startsWith("projection changed")) {
            RenderCoreLog.info("Temporal projection reset | " + snapshot.resetReason());
        }

        // The metadata event is early enough to capture matrices, but the world target
        // may still receive the first-person hand afterwards. Copy color+depth at
        // GameRenderer.renderLevel RETURN instead, immediately before compositing.
        if (snapshot.consecutiveFrames() <= 1
                && (config.isTemporalColorHistoryCapture() || config.isTemporalReconstructionEnabled())) {
            TemporalColorHistory.invalidate(snapshot.resetReason());
        }

        if (!graphicsInfoLogged) {
            renderer = safeGlString(GL11.GL_RENDERER, "unknown GPU");
            graphicsApi = "OpenGL " + safeGlString(GL11.GL_VERSION, "unknown");
            RenderCoreLog.info("TemporalBackend | active graphics context=" + graphicsApi + " | renderer=" + renderer);
            graphicsInfoLogged = true;
        }
        if (config.isFrameGenerationDiagnostics() && !capabilityReportLogged) {
            List<String> report = FrameGenerationCapabilityReport.build(renderer, graphicsApi);
            for (String line : report) RenderCoreLog.info("FGCapability | " + line);
            capabilityReportLogged = true;
        }
    }

    private static int safeTextureId(RenderTarget target, boolean color) {
        try {
            return color ? target.getColorTextureId() : target.getDepthTextureId();
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    private static String safeGlString(int name, String fallback) {
        try {
            String value = GL11.glGetString(name);
            return value == null || value.isBlank() ? fallback : value;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    /**
     * Captures the completed world target immediately before it is composited to the
     * native-resolution output. This keeps first-person hand/depth writes in sync with
     * the history image while using matrices recorded at AFTER_LEVEL.
     */
    public static TemporalColorHistory.CaptureResult captureFrameHistory(RenderTarget source) {
        RenderCoreConfig config = RenderCoreConfig.get();
        boolean captureEnabled = config.isEnabled()
                && (config.isTemporalColorHistoryCapture() || config.isTemporalReconstructionEnabled());
        if (!captureEnabled) return null;
        if (source == null || source.width <= 0 || source.height <= 0) {
            invalidateMissedCapture("completed world target unavailable");
            return null;
        }

        TemporalFrameTracker.Snapshot snapshot = TRACKER.snapshot();
        TemporalFrameTracker.FrameSample frame = snapshot.current();
        if (frame == null) {
            invalidateMissedCapture("waiting for current AFTER_LEVEL metadata");
            return null;
        }
        long age = System.nanoTime() - frame.timestampNanos();
        if (age < 0L || age > 250_000_000L) {
            invalidateMissedCapture("stale camera metadata");
            return null;
        }
        if (frame.width() != source.width || frame.height() != source.height) {
            invalidateMissedCapture("render target and camera metadata dimensions differ");
            return null;
        }
        if (!snapshot.metadataHistoryValid()) TemporalColorHistory.invalidate(snapshot.resetReason());

        TemporalColorHistory.CaptureResult result = TemporalColorHistory.capture(
                source.getColorTextureId(), source.getDepthTextureId(),
                source.width, source.height, frame.dimension());
        if (!result.captured()) {
            invalidateMissedCapture("history capture missed a frame: " + result.status());
        } else {
            lastMissedCaptureStatus = "";
        }
        return result;
    }

    /**
     * A GPU history slot and camera metadata are an inseparable frame pair. On
     * any missed capture, discard both sides so a later successful copy cannot
     * be reprojected with matrices from a different frame. Dedupe the warning:
     * a fail-closed capture backend may report the same failure every frame.
     */
    private static void invalidateMissedCapture(String reason) {
        TemporalColorHistory.invalidate(reason);
        TRACKER.clear();
        if (!reason.equals(lastMissedCaptureStatus)) {
            RenderCoreLog.warn("Temporal frame/history pair reset | " + reason);
            lastMissedCaptureStatus = reason;
        }
    }

    /** Called from the per-frame event; logging stays out of the rendering stage. */
    public static void tick(long nowNanos) {
        RenderCoreConfig config = RenderCoreConfig.get();
        boolean temporalEnabled = config.isEnabled() && config.isTemporalInputDiagnostics();
        boolean frameGenEnabled = config.isEnabled() && config.isFrameGenerationDiagnostics();
        boolean historyCaptureEnabled = config.isEnabled()
                && (config.isTemporalColorHistoryCapture() || config.isTemporalReconstructionEnabled());
        boolean reconstructionEnabled = config.isEnabled() && config.isTemporalReconstructionEnabled();
        boolean opticalFlowRequested = config.isTemporalOpticalFlowEnabled()
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.OPTICAL_FLOW
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.FLOW_CONFIDENCE
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.CONSISTENCY;
        // Feature toggles can release multiple independent GL owners in the same
        // frame. A deletion failure in one owner must not skip the remaining close
        // operation or leave the transition flags stale (which would retry cleanup
        // on every subsequent frame).
        GlResourceCleanup transitionCleanup = new GlResourceCleanup();
        if (!historyCaptureEnabled && wasHistoryCaptureEnabled) {
            transitionCleanup.attempt(TemporalColorHistory::close);
            lastMissedCaptureStatus = "";
        }
        if (!reconstructionEnabled && wasTemporalReconstructionEnabled) {
            transitionCleanup.attempt(TemporalReconstruction::close);
        }
        try {
            transitionCleanup.finish();
        } catch (RuntimeException exception) {
            RenderCoreLog.error(
                    "Temporal feature shutdown encountered a GL resource cleanup failure; remaining owners were still closed.",
                    exception);
        }
        if (!temporalEnabled && !frameGenEnabled && !historyCaptureEnabled) {
            if (wasTemporalEnabled || wasFrameGenEnabled || wasHistoryCaptureEnabled) TRACKER.clear();
            wasTemporalEnabled = false;
            wasFrameGenEnabled = false;
            wasHistoryCaptureEnabled = false;
            wasTemporalReconstructionEnabled = false;
            nextLogNanos = 0L;
            graphicsInfoLogged = false;
            capabilityReportLogged = false;
            renderer = "unknown";
            graphicsApi = "unknown";
            return;
        }
        if ((!temporalEnabled && wasTemporalEnabled) || (!frameGenEnabled && wasFrameGenEnabled)
                || (!historyCaptureEnabled && wasHistoryCaptureEnabled)) {
            TRACKER.clear();
            nextLogNanos = 0L;
        }
        wasTemporalEnabled = temporalEnabled;
        wasFrameGenEnabled = frameGenEnabled;
        wasHistoryCaptureEnabled = historyCaptureEnabled;
        wasTemporalReconstructionEnabled = reconstructionEnabled;
        if (nextLogNanos != 0L && nowNanos < nextLogNanos) return;
        nextLogNanos = nowNanos + LOG_INTERVAL_NANOS;

        TemporalFrameTracker.Snapshot s = TRACKER.snapshot();
        TemporalFrameTracker.FrameSample frame = s.current();
        if (temporalEnabled || historyCaptureEnabled) {
            String target = frame == null ? "none" : frame.width() + "x" + frame.height();
            String color = frame == null ? "none" : (frame.colorTextureId() > 0 ? "id=" + frame.colorTextureId() : "missing");
            String depth = frame == null ? "none" : (frame.depthTextureId() > 0 ? "id=" + frame.depthTextureId() : "missing");
            RenderCoreLog.info(String.format(Locale.ROOT,
                    "TemporalInputs | frames=%d | metadata-history=%s | consecutive=%d | target=%s | color-texture=%s | depth-texture=%s | frame-delta=%.2fms | camera-delta=%.3f blocks | yaw-delta=%.2f | pitch-delta=%.2f | modelview-hash=%s | projection-hash=%s | object-motion-vectors=missing | camera-motion-vector-field=%s | image-space-optical-flow=%s | camera-reprojection=experimental | jitter=off | reactive-mask=missing | %s | reset=%s",
                    s.frameCount(), s.metadataHistoryValid(), s.consecutiveFrames(), target, color, depth,
                    s.frameIntervalMs(), s.cameraDeltaBlocks(), s.yawDeltaDegrees(), s.pitchDeltaDegrees(),
                    frame == null ? "none" : Long.toHexString(frame.modelViewHash()),
                    frame == null ? "none" : Long.toHexString(frame.projectionHash()),
                    reconstructionEnabled ? CameraMotionVectorPass.statusLine() : "inactive",
                    reconstructionEnabled && opticalFlowRequested ? OpticalFlowPass.statusLine() : "disabled",
                    historyCaptureEnabled ? TemporalColorHistory.statusLine() : "color-history=capture-disabled",
                    s.resetReason()));
        }
        if (frameGenEnabled) {
            RenderCoreLog.info("FrameGenerationReadiness | " + (frame == null ? "waiting for AFTER_LEVEL camera/target sample" :
                    "source-frame-metadata=" + s.consecutiveFrames() + " | camera-history=" + s.metadataHistoryValid()
                            + " | " + (historyCaptureEnabled ? TemporalColorHistory.statusLine() : "color-history=disabled")
                            + " | depth-texture=" + (frame.depthTextureId() > 0)
                            + " | camera-motion-vector-field=" + CameraMotionVectorPass.statusLine()
                            + " | experimental-image-flow=" + (reconstructionEnabled && opticalFlowRequested ? OpticalFlowPass.statusLine() : "disabled")
                            + " | native-object-motion-vectors=false | UI-composition=not-integrated | present-hook=missing"
                            + " | status=NOT_READY"));
            RenderCoreLog.info("FrameGenerationTargets | " + FrameGenerationCapabilityReport.compactSummary(renderer, graphicsApi));
        }
    }

    public static String temporalOverlayLine() {
        TemporalFrameTracker.Snapshot s = TRACKER.snapshot();
        TemporalFrameTracker.FrameSample frame = s.current();
        if (frame == null) return "Temporal: waiting for world sample";
        RenderCoreConfig config = RenderCoreConfig.get();
        boolean historyEnabled = config.isTemporalColorHistoryCapture() || config.isTemporalReconstructionEnabled();
        String history = historyEnabled ? (TemporalColorHistory.snapshotHasPrevious() ? "ready" : "warm") : "off";
        String mode = config.isTemporalReconstructionEnabled() ? "camera reprojection" : "monitor";
        String resolve = config.isTemporalReconstructionEnabled() ? TemporalReconstruction.statusLine() : "resolve=off";
        String stability = config.isTemporalStabilityGuardEnabled() ? "guard ON" : "guard OFF";
        String vectors = config.isTemporalReconstructionEnabled() ? CameraMotionVectorPass.statusLine() : "vectors=off";
        boolean flowRequested = config.isTemporalOpticalFlowEnabled()
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.OPTICAL_FLOW
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.FLOW_CONFIDENCE
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.CONSISTENCY;
        String flow = config.isTemporalReconstructionEnabled() && flowRequested ? OpticalFlowPass.statusLine() : "optflow=off";
        return "Temporal: " + mode + " | hist " + history + " | depth "
                + (frame.depthTextureId() > 0 ? "OK" : "--") + " | " + vectors
                + " | " + flow + " | " + config.getMotionVectorDebugMode().name().toLowerCase(Locale.ROOT)
                + " | " + stability + " | " + resolve;
    }

    public static String frameGenerationOverlayLine() {
        TemporalFrameTracker.Snapshot s = TRACKER.snapshot();
        RenderCoreConfig config = RenderCoreConfig.get();
        boolean flowRequested = config.isTemporalOpticalFlowEnabled()
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.OPTICAL_FLOW
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.FLOW_CONFIDENCE
                || config.getMotionVectorDebugMode() == dev.rendercore.config.MotionVectorDebugMode.CONSISTENCY;
        String flow = flowRequested ? "image-flow experimental" : "camera-vectors only";
        return "FG: locked | hist " + s.consecutiveFrames() + " | " + flow + " | native object-vectors missing | present --";
    }

    /**
     * Invalidates both camera metadata and GPU history after an interrupted world pass.
     * The next successful frames must warm up a fresh, aligned history pair.
     */
    public static void invalidateHistory(String reason) {
        invalidateMissedCapture(reason == null ? "world pass interrupted" : reason);
    }

    /** Clears session metadata before the Minecraft render context is torn down. */
    public static void close() {
        TRACKER.clear();
        nextLogNanos = 0L;
        wasTemporalEnabled = false;
        wasFrameGenEnabled = false;
        wasHistoryCaptureEnabled = false;
        wasTemporalReconstructionEnabled = false;
        renderer = "unknown";
        graphicsApi = "unknown";
        graphicsInfoLogged = false;
        capabilityReportLogged = false;
        lastMissedCaptureStatus = "";
    }

    public static TemporalFrameTracker.Snapshot snapshot() {
        return TRACKER.snapshot();
    }
}
