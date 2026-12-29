package dev.rendercore.config;

/** Selects the post-upscale sharpening pass independently from image reconstruction. */
public enum SharpeningMode {
    AUTO,
    OFF,
    CAS_ADAPTIVE,
    FSR1_RCAS
}
