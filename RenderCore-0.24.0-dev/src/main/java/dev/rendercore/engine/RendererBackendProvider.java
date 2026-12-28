package dev.rendercore.engine;

/**
 * Describes a renderer backend. External backends may be managed by another mod;
 * registering metadata does not initialize or take ownership of their native device.
 */
public interface RendererBackendProvider extends ProviderDescriptor {
    default ProviderKind kind() { return ProviderKind.RENDERER_BACKEND; }
    RendererApi api();
    boolean ownsPresentation();
    boolean supportsShaderPacks();
    boolean supportsGpuInterop();
}
