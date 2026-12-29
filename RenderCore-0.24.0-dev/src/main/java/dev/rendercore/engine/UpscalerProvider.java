package dev.rendercore.engine;

/**
 * Extension point for spatial and temporal upscalers.
 * Implementations must not assume OpenGL, DX12 or Vulkan; they declare their capabilities.
 */
public interface UpscalerProvider extends ProviderDescriptor {
    default ProviderKind kind() {
        return supportsTemporalHistory() ? ProviderKind.TEMPORAL_UPSCALER : ProviderKind.SPATIAL_UPSCALER;
    }
    default java.util.Set<RendererApi> supportedRendererApis() { return java.util.Set.of(RendererApi.OPENGL); }
    boolean supportsTemporalHistory();
    boolean requiresMotionVectors();
    boolean requiresDepthBuffer();
    boolean supportsShaderPacks();
}
