package dev.rendercore.engine;

/**
 * Describes a renderer backend. External backends may be managed by another mod;
 * registering metadata does not initialize or take ownership of their native device.
 */
public interface RendererBackendProvider extends ProviderDescriptor {
    default ProviderKind kind() { return ProviderKind.RENDERER_BACKEND; }

    /** GPU API used internally to execute rendering work. */
    RendererApi api();

    /**
     * API exposed to Minecraft/LWJGL for issuing rendering commands.
     * Most current Minecraft render paths use OpenGL, including translation layers.
     */
    default RendererCommandApi commandApi() { return RendererCommandApi.OPENGL; }

    boolean ownsPresentation();
    boolean supportsShaderPacks();
    boolean supportsGpuInterop();
}
