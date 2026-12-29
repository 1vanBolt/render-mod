package dev.rendercore.engine;

import java.util.Set;

/** Dependency-free verification of the unified provider catalog and fail-safe selection rules. */
public final class UnifiedProviderCatalogSmokeTest {
    private UnifiedProviderCatalogSmokeTest() {}

    public static void main(String[] args) {
        RenderCoreProviderCatalog catalog = RenderCoreProviderCatalog.createDefault(Set.of("apirender", "ggtu"));
        require(catalog.backends().find("opengl").orElseThrow().info().isAvailable(), "OpenGL must remain available");
        require(catalog.backends().find("opengl").orElseThrow().kind() == ProviderKind.RENDERER_BACKEND,
                "OpenGL provider category must be renderer backend");
        require(catalog.upscalers().find("rendercore.fsr1").orElseThrow().kind() == ProviderKind.SPATIAL_UPSCALER,
                "FSR1 must be classified as spatial");
        require(catalog.sharpeners().find("rendercore.cas").orElseThrow().kind() == ProviderKind.SHARPENING,
                "CAS must be classified as sharpening");
        require(catalog.frameGenerators().find("ggtu.framegen").orElseThrow().kind() == ProviderKind.FRAME_GENERATION,
                "GGTU FG must be classified as frame generation");
        require(catalog.backends().find("apirender.dx12").orElseThrow().info().status() == ProviderStatus.EXTERNAL_PRESENT,
                "APIRender presence must be represented as externally managed");
        RendererBackendProvider apirender = catalog.backends().find("apirender.dx12").orElseThrow();
        require(apirender.commandApi() == RendererCommandApi.OPENGL,
                "APIRender must expose the OpenGL command API to Minecraft");
        require(apirender.api() == RendererApi.DIRECT3D12,
                "APIRender DX12 provider must report Direct3D 12 as its GPU execution API");
        RendererBackendProvider apirenderVk = catalog.backends().find("apirender.vulkan").orElseThrow();
        require(apirenderVk.commandApi() == RendererCommandApi.OPENGL && apirenderVk.api() == RendererApi.VULKAN,
                "APIRender Vulkan must keep OpenGL commands separate from Vulkan execution");
        require(catalog.upscalers().find("rendercore.fsr1").orElseThrow().info().isAvailable(),
                "Built-in FSR1 spatial provider must be available");
        require(catalog.upscalers().find("ggtu.temporal").orElseThrow().info().status() == ProviderStatus.EXTERNAL_PRESENT,
                "GGTU must remain an external provider until a supported integration exists");

        RenderPipelineResolver resolver = new RenderPipelineResolver(catalog);
        RenderPipelineResolution fallback = resolver.resolve(new RenderPipelineRequest(
                "apirender.dx12", "rendercore.fsr1", "rendercore.camera_reprojection", "rendercore.cas",
                "ggtu.framegen", "vira.shadow_policy", true, false, true, false, false));
        require("opengl".equals(fallback.rendererBackendId()), "External backend must not be activated by metadata alone");
        require("off".equals(fallback.temporalUpscalerId()), "Experimental temporal provider must fail closed");
        require("rendercore.fsr1".equals(fallback.spatialUpscalerId()), "Failed temporal path should use the requested spatial fallback");
        require("rendercore.cas".equals(fallback.sharpeningProviderId()), "CAS should remain available after spatial fallback.");
        require("off".equals(fallback.frameGenerationProviderId()), "External frame generation must not be activated without a bridge");
        require("off".equals(fallback.shadowSchedulerId()), "Unintegrated shadow scheduler must fail closed");
        require(fallback.diagnostics().size() >= 4, "Disabled provider choices must explain why");

        catalog.frameGenerators().register(new FrameGenerationProvider() {
            @Override public ProviderInfo info() { return new ProviderInfo("test.framegen", "Test FG", ProviderStatus.AVAILABLE, ""); }
            @Override public int minimumMultiplier() { return 2; }
            @Override public int maximumMultiplier() { return 2; }
            @Override public boolean requiresMotionVectors() { return true; }
            @Override public boolean requiresDepthBuffer() { return true; }
            @Override public boolean requiresOpticalFlow() { return true; }
            @Override public boolean supportsHudExclusion() { return true; }
            @Override public boolean supportsShaderPacks() { return true; }
        });
        RenderPipelineResolution noInputs = resolver.resolve(new RenderPipelineRequest(
                "opengl", "off", "off", "off", "test.framegen", "off", false, false, false, false, true));
        require("off".equals(noInputs.frameGenerationProviderId()), "Frame generation must fail closed without required inputs");
        RenderPipelineResolution allInputs = resolver.resolve(new RenderPipelineRequest(
                "opengl", "off", "off", "off", "test.framegen", "off", false, true, true, true, true));
        require("test.framegen".equals(allInputs.frameGenerationProviderId()), "Frame generation should resolve when declared inputs exist");

        RenderPipelineResolution nativeCas = resolver.resolve(new RenderPipelineRequest(
                "opengl", "off", "off", "rendercore.cas", "off", "off", false, false, false, false, false));
        require("rendercore.cas".equals(nativeCas.sharpeningProviderId()), "CAS should support native-resolution sharpening");
        RenderPipelineResolution spatial = resolver.resolve(new RenderPipelineRequest(
                "opengl", "rendercore.fsr1", "off", "rendercore.rcas", "off", "off", false, false, false, false, false));
        require("opengl".equals(spatial.rendererBackendId()), "Native OpenGL should stay selected");
        require("rendercore.fsr1".equals(spatial.spatialUpscalerId()), "FSR1 spatial should resolve");
        require("off".equals(spatial.temporalUpscalerId()), "Temporal should be off when not requested");
        require("rendercore.rcas".equals(spatial.sharpeningProviderId()), "RCAS should resolve after FSR1 spatial");

        RenderCoreProviderCatalog empty = RenderCoreProviderCatalog.createDefault(Set.of());
        require(empty.backends().find("apirender.dx12").orElseThrow().info().status() == ProviderStatus.EXTERNAL_REQUIRED,
                "APIRender must not be assumed present");
        require(empty.upscalers().find("ggtu.temporal").orElseThrow().info().status() == ProviderStatus.EXTERNAL_REQUIRED,
                "GGTU must not be assumed present");

        System.out.println("PASS | backends=" + catalog.backends().size()
                + " | upscalers=" + catalog.upscalers().size()
                + " | sharpeners=" + catalog.sharpeners().size()
                + " | framegen=" + catalog.frameGenerators().size()
                + " | shadows=" + catalog.shadowSchedulers().size());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
