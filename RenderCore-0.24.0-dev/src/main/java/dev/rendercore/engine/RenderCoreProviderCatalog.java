package dev.rendercore.engine;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Default unified provider catalog. Third-party renderer mods remain external owners until
 * they expose a supported integration API; this catalog never initializes their native backends.
 */
public final class RenderCoreProviderCatalog {
    private final ProviderRegistry<RendererBackendProvider> backends = new ProviderRegistry<>();
    private final ProviderRegistry<UpscalerProvider> upscalers = new ProviderRegistry<>();
    private final ProviderRegistry<FrameGenerationProvider> frameGenerators = new ProviderRegistry<>();
    private final ProviderRegistry<ShadowSchedulerProvider> shadowSchedulers = new ProviderRegistry<>();
    private final ProviderRegistry<SharpeningProvider> sharpeners = new ProviderRegistry<>();

    private RenderCoreProviderCatalog(Set<String> loadedModIds) {
        backends.register(new OpenGlBackend());
        backends.register(new ExternalBackend("apirender.dx12", "APIRender Direct3D 12", RendererApi.DIRECT3D12,
                externalStatus(loadedModIds, Set.of("apirender", "dx12gl")),
                "APIRender owns LWJGL/OpenGL translation and presentation. RenderCore does not initialize a second DX12 device."));
        backends.register(new ExternalBackend("apirender.vulkan", "APIRender Vulkan", RendererApi.VULKAN,
                externalStatus(loadedModIds, Set.of("apirender", "dx12gl")),
                "Vulkan is managed by APIRender; a RenderCore backend bridge is not connected yet."));

        upscalers.register(new BuiltinUpscaler("rendercore.bilinear", "Bilinear Spatial", ProviderStatus.AVAILABLE,
                "Native linear blit path.", false, false, false, true));
        upscalers.register(new BuiltinUpscaler("rendercore.nearest", "Nearest Spatial", ProviderStatus.AVAILABLE,
                "Built-in nearest-neighbour spatial path.", false, false, false, true));
        upscalers.register(new BuiltinUpscaler("rendercore.bicubic", "Bicubic Spatial", ProviderStatus.AVAILABLE,
                "Built-in bicubic spatial path.", false, false, false, true));
        upscalers.register(new BuiltinUpscaler("rendercore.lanczos2", "Lanczos2 Spatial", ProviderStatus.AVAILABLE,
                "Built-in Lanczos2 spatial path.", false, false, false, true));
        upscalers.register(new BuiltinUpscaler("rendercore.fsr1", "RenderCore FSR 1 Spatial", ProviderStatus.AVAILABLE,
                "Built-in EASU/RCAS spatial path is implemented in the OpenGL renderer.", false, false, false, true));
        upscalers.register(new BuiltinUpscaler("rendercore.camera_reprojection", "RenderCore Camera Reprojection",
                ProviderStatus.EXPERIMENTAL,
                "Experimental temporal path; previous runtime tests reported GL error 0x502 during fullscreen composite.",
                true, true, true, false));
        upscalers.register(new BuiltinUpscaler("ggtu.temporal", "GGTU Temporal (external)",
                externalStatus(loadedModIds, Set.of("ggtu", "neoggtu")),
                "GGTU 1.21.1 NeoForge is an external ARR-licensed project. No redistribution or direct control API is integrated.",
                true, true, true, true));

        frameGenerators.register(new BuiltinFrameGeneration("rendercore.framegen", "RenderCore Frame Generation",
                ProviderStatus.NOT_IMPLEMENTED,
                "Core interpolation experiments exist, but no validated in-game generated-frame presentation path is connected.",
                2, 2, true, true, false, true, true));
        frameGenerators.register(new BuiltinFrameGeneration("ggtu.framegen", "GGTU Frame Generation (external)",
                externalStatus(loadedModIds, Set.of("ggtu", "neoggtu")),
                "External GGTU provider detected or required; a supported integration API and redistribution permission are not available.",
                2, 6, true, true, true, true, true));

        shadowSchedulers.register(new ViraShadowPolicy());

        sharpeners.register(new BuiltinSharpener("rendercore.cas", "AMD FidelityFX CAS", ProviderStatus.AVAILABLE,
                "Built-in CAS adaptive sharpening pass.", true, true, true));
        sharpeners.register(new BuiltinSharpener("rendercore.rcas", "AMD FidelityFX RCAS", ProviderStatus.AVAILABLE,
                "Built-in RCAS sharpening pass paired with the FSR1 spatial path.", true, false, false));
    }

    public static RenderCoreProviderCatalog createDefault(Collection<String> loadedModIds) {
        Set<String> normalized = loadedModIds == null ? Set.of() : loadedModIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(id -> id.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        return new RenderCoreProviderCatalog(normalized);
    }

    private static ProviderStatus externalStatus(Set<String> loaded, Set<String> aliases) {
        return aliases.stream().map(id -> id.toLowerCase(Locale.ROOT)).anyMatch(loaded::contains)
                ? ProviderStatus.EXTERNAL_PRESENT : ProviderStatus.EXTERNAL_REQUIRED;
    }

    public ProviderRegistry<RendererBackendProvider> backends() { return backends; }
    public ProviderRegistry<UpscalerProvider> upscalers() { return upscalers; }
    public ProviderRegistry<FrameGenerationProvider> frameGenerators() { return frameGenerators; }
    public ProviderRegistry<ShadowSchedulerProvider> shadowSchedulers() { return shadowSchedulers; }
    public ProviderRegistry<SharpeningProvider> sharpeners() { return sharpeners; }

    private record OpenGlBackend() implements RendererBackendProvider {
        @Override public ProviderInfo info() { return new ProviderInfo("opengl", "Native OpenGL", ProviderStatus.AVAILABLE, ""); }
        @Override public RendererApi api() { return RendererApi.OPENGL; }
        @Override public boolean ownsPresentation() { return true; }
        @Override public boolean supportsShaderPacks() { return true; }
        @Override public boolean supportsGpuInterop() { return false; }
    }

    private record ExternalBackend(String id, String name, RendererApi api, ProviderStatus status, String reason)
            implements RendererBackendProvider {
        /** Compatibility backends still receive OpenGL commands from Minecraft/LWJGL. */
        @Override public RendererCommandApi commandApi() { return RendererCommandApi.OPENGL; }
        @Override public ProviderInfo info() { return new ProviderInfo(id, name, status, reason); }
        @Override public boolean ownsPresentation() { return status == ProviderStatus.EXTERNAL_PRESENT; }
        @Override public boolean supportsShaderPacks() { return true; }
        @Override public boolean supportsGpuInterop() { return false; }
    }

    private record BuiltinUpscaler(String id, String name, ProviderStatus status, String reason,
                                   boolean temporal, boolean motionVectors, boolean depth, boolean shaderPacks)
            implements UpscalerProvider {
        @Override public ProviderInfo info() { return new ProviderInfo(id, name, status, reason); }
        @Override public boolean supportsTemporalHistory() { return temporal; }
        @Override public boolean requiresMotionVectors() { return motionVectors; }
        @Override public boolean requiresDepthBuffer() { return depth; }
        @Override public boolean supportsShaderPacks() { return shaderPacks; }
    }

    private record BuiltinFrameGeneration(String id, String name, ProviderStatus status, String reason,
                                          int minimumMultiplier, int maximumMultiplier,
                                          boolean motionVectors, boolean depth, boolean opticalFlow, boolean hudExclusion,
                                          boolean shaderPacks)
            implements FrameGenerationProvider {
        @Override public ProviderInfo info() { return new ProviderInfo(id, name, status, reason); }
        @Override public boolean requiresMotionVectors() { return motionVectors; }
        @Override public boolean requiresDepthBuffer() { return depth; }
        @Override public boolean requiresOpticalFlow() { return opticalFlow; }
        @Override public boolean supportsHudExclusion() { return hudExclusion; }
        @Override public boolean supportsShaderPacks() { return shaderPacks; }
    }

    private record BuiltinSharpener(String id, String name, ProviderStatus status, String reason,
                                    boolean spatial, boolean temporal, boolean nativeResolution) implements SharpeningProvider {
        @Override public ProviderInfo info() { return new ProviderInfo(id, name, status, reason); }
        @Override public boolean supportsSpatialUpscaling() { return spatial; }
        @Override public boolean supportsTemporalUpscaling() { return temporal; }
        @Override public boolean supportsNativeResolution() { return nativeResolution; }
    }

    private record ViraShadowPolicy() implements ShadowSchedulerProvider {
        @Override public ProviderInfo info() {
            return new ProviderInfo("vira.shadow_policy", "Vira-style Shadow Scheduler", ProviderStatus.EXPERIMENTAL,
                    "Scheduling policy exists, but live Iris shadow-map interception/invalidation is not integrated yet.");
        }
        @Override public boolean requiresShaderPack() { return true; }
        @Override public boolean requiresCameraState() { return true; }
        @Override public boolean invalidatesOnMovingCasters() { return true; }
    }
}
