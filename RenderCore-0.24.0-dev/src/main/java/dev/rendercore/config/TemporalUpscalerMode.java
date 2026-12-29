package dev.rendercore.config;

/** Temporal reconstruction providers that have an actual OpenGL render path. */
public enum TemporalUpscalerMode {
    NOT_CONNECTED,
    RENDERCORE_CAMERA_REPROJECTION
}
