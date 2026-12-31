package dev.rendercore.engine;

/** Availability is explicit: experimental or external-only providers are never auto-selected. */
public enum ProviderStatus {
    AVAILABLE,
    EXPERIMENTAL,
    EXTERNAL_REQUIRED,
    EXTERNAL_PRESENT,
    NOT_IMPLEMENTED,
    MISSING_HARDWARE,
    MISSING_RENDER_BACKEND,
    MISSING_REQUIRED_MOD,
    INCOMPATIBLE_SHADER_PIPELINE,
    DISABLED_BY_USER
}
