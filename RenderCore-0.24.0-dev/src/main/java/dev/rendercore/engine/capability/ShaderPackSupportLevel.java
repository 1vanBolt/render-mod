package dev.rendercore.engine.capability;

/**
 * Evidence-backed level of shaderpack integration. COEXISTENCE_ONLY does not
 * claim that third-party moving geometry is adapted to Iris.
 */
public enum ShaderPackSupportLevel {
    NOT_APPLICABLE,
    FLYWHEEL_ABSENT,
    COEXISTENCE_ONLY,
    FALLBACK_ADAPTED,
    NATIVE_EXTENSION,
    UNKNOWN
}
