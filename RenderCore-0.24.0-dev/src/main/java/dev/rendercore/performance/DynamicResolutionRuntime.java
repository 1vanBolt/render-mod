package dev.rendercore.performance;

import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.config.UpscalerMode;

/** Shared runtime-effective-scale contract for frame events and WorldRenderScaler. */
public final class DynamicResolutionRuntime {
    private static final DynamicResolutionController CONTROLLER = new DynamicResolutionController();

    private DynamicResolutionRuntime() {
    }

    public static void update(RenderCoreConfig config, boolean worldAvailable) {
        boolean capabilitySupported = config.isEnabled()
                && config.isDynamicResolution()
                && worldAvailable
                && canUpscaleReducedTarget(config);
        CONTROLLER.configure(
                capabilitySupported,
                config.getRenderScale(),
                config.getDynamicResolutionMinScale(),
                config.getDynamicResolutionTargetFps());
    }

    public static void recordFrameNanos(long frameNanos) {
        CONTROLLER.recordFrameNanos(frameNanos);
    }

    public static int effectiveScale() {
        return CONTROLLER.getEffectiveScale();
    }

    public static DynamicResolutionController.Snapshot snapshot() {
        return CONTROLLER.snapshot();
    }

    public static String diagnosticsLine() {
        DynamicResolutionController.Snapshot snapshot = CONTROLLER.snapshot();
        String state = switch (snapshot.state()) {
            case DISABLED -> "disabled";
            case WARMING_UP -> "warming up";
            case HOLDING -> "holding";
            case DOWNSCALING -> "downscaling";
            case RECOVERING -> "recovering";
        };
        return "Dynamic " + snapshot.effectiveScale() + "% | " + state
                + " | target " + snapshot.targetFps() + " FPS"
                + " | min " + snapshot.minimumScale() + "%";
    }

    public static void reset() {
        CONTROLLER.resetToBase();
    }

    private static boolean canUpscaleReducedTarget(RenderCoreConfig config) {
        UpscalerMode mode = config.getUpscalerMode();
        if (mode == UpscalerMode.NATIVE) {
            return config.isTemporalReconstructionEnabled();
        }
        return mode == UpscalerMode.AUTO
                || mode == UpscalerMode.BILINEAR_SPATIAL
                || mode == UpscalerMode.NEAREST_SPATIAL
                || mode == UpscalerMode.BICUBIC_SPATIAL
                || mode == UpscalerMode.LANCZOS2_SPATIAL
                || mode == UpscalerMode.FSR1_SPATIAL;
    }
}
