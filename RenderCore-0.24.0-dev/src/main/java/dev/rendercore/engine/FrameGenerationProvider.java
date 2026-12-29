package dev.rendercore.engine;

/** Provider SPI for generated/interpolated frames. */
public interface FrameGenerationProvider extends ProviderDescriptor {
    default ProviderKind kind() { return ProviderKind.FRAME_GENERATION; }
    default java.util.Set<RendererApi> supportedRendererApis() { return java.util.Set.of(RendererApi.OPENGL); }
    int minimumMultiplier();
    int maximumMultiplier();
    boolean requiresMotionVectors();
    boolean requiresDepthBuffer();
    boolean requiresOpticalFlow();
    boolean supportsHudExclusion();
    boolean supportsShaderPacks();
}
