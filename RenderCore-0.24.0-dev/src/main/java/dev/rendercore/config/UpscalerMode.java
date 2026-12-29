package dev.rendercore.config;

/** Implemented spatial reconstruction paths exposed by the RenderCore settings page. */
public enum UpscalerMode {
    AUTO,
    NATIVE,
    BILINEAR_SPATIAL,
    NEAREST_SPATIAL,
    BICUBIC_SPATIAL,
    LANCZOS2_SPATIAL,
    FSR1_SPATIAL
}
