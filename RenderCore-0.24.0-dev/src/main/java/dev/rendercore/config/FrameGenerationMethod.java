package dev.rendercore.config;

/** Preferred interpolation strategy, independent from the vendor/backend provider. */
public enum FrameGenerationMethod {
    FRAME_BLEND,
    MOTION_VECTORS,
    OPTICAL_FLOW;

    /** True when the standalone core algorithm exists; this does not imply in-game rendering integration. */
    public boolean hasCoreImplementation() {
        return true;
    }
}
