package dev.rendercore.config;

/** Preferred frame-generation backend. A selection is not active until a compatible backend is registered. */
public enum FrameGenerationProviderMode {
    AUTO,
    RENDERCORE,
    AMD_FSR3,
    INTEL_XESS,
    NVIDIA_DLSS,
    MEASU
}
