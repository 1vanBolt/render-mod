package dev.rendercore.engine;

/** Functional category of a RenderCore provider. */
public enum ProviderKind {
    RENDERER_BACKEND,
    SPATIAL_UPSCALER,
    TEMPORAL_UPSCALER,
    FRAME_GENERATION,
    SHADOW_SCHEDULER,
    SHARPENING
}
