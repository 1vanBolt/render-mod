package dev.rendercore.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Validates requested providers and fails closed to known-safe options.
 * This class performs no rendering and is intentionally dependency-free for testing.
 */
public final class RenderPipelineResolver {
    private final ProviderRegistry<RendererBackendProvider> backends;
    private final ProviderRegistry<UpscalerProvider> upscalers;
    private final ProviderRegistry<FrameGenerationProvider> frameGenerators;
    private final ProviderRegistry<ShadowSchedulerProvider> shadowSchedulers;
    private final ProviderRegistry<SharpeningProvider> sharpeners;

    public RenderPipelineResolver(RenderCoreProviderCatalog catalog) {
        this.backends = catalog.backends();
        this.upscalers = catalog.upscalers();
        this.frameGenerators = catalog.frameGenerators();
        this.shadowSchedulers = catalog.shadowSchedulers();
        this.sharpeners = catalog.sharpeners();
    }

    public RenderPipelineResolution resolve(RenderPipelineRequest request) {
        List<String> diagnostics = new ArrayList<>();

        String backendId = resolveBackend(request.rendererBackendId(), diagnostics);
        RendererBackendProvider backend = backends.find(backendId).orElseThrow();

        String spatialId = "off";
        String temporalId = "off";
        boolean temporalRequested = !"off".equalsIgnoreCase(request.temporalUpscalerId());
        boolean spatialRequested = !"off".equalsIgnoreCase(request.spatialUpscalerId());

        // The frame pipeline accepts one reconstruction provider at a time.
        if (temporalRequested && spatialRequested) {
            diagnostics.add("Both spatial and temporal upscalers were requested; temporal selection takes precedence.");
        }

        if (temporalRequested) {
            UpscalerProvider provider = upscalers.find(request.temporalUpscalerId()).orElse(null);
            if (isUsable(provider, backend, request, diagnostics, "temporal upscaler")) {
                temporalId = provider.info().id();
            } else if (spatialRequested) {
                diagnostics.add("Temporal reconstruction did not resolve; trying the requested spatial fallback.");
                UpscalerProvider spatialFallback = upscalers.find(request.spatialUpscalerId()).orElse(null);
                if (isUsable(spatialFallback, backend, request, diagnostics, "spatial fallback")) {
                    spatialId = spatialFallback.info().id();
                }
            }
        } else if (spatialRequested) {
            UpscalerProvider provider = upscalers.find(request.spatialUpscalerId()).orElse(null);
            if (isUsable(provider, backend, request, diagnostics, "spatial upscaler")) {
                spatialId = provider.info().id();
            }
        }

        String sharpeningId = resolveSharpening(request.sharpeningProviderId(), spatialId, temporalId, diagnostics);

        String frameGenerationId = "off";
        if (!"off".equalsIgnoreCase(request.frameGenerationProviderId())) {
            FrameGenerationProvider provider = frameGenerators.find(request.frameGenerationProviderId()).orElse(null);
            String failure = frameGenerationFailure(provider, backend, request);
            if (failure == null) {
                frameGenerationId = provider.info().id();
            } else {
                diagnostics.add("Frame generation disabled: " + failure);
            }
        }

        String shadowSchedulerId = "off";
        if (!"off".equalsIgnoreCase(request.shadowSchedulerId())) {
            ShadowSchedulerProvider provider = shadowSchedulers.find(request.shadowSchedulerId()).orElse(null);
            if (provider == null) {
                diagnostics.add("Shadow scheduler '" + request.shadowSchedulerId() + "' is not registered.");
            } else if (!provider.info().isAvailable()) {
                diagnostics.add("Shadow scheduler '" + request.shadowSchedulerId() + "' is unavailable: " + provider.info().reason());
            } else if (provider.requiresShaderPack() && !request.shaderPackActive()) {
                diagnostics.add("Shadow scheduler '" + request.shadowSchedulerId() + "' requires an active shader pack.");
            } else {
                shadowSchedulerId = provider.info().id();
            }
        }

        return new RenderPipelineResolution(backendId, spatialId, temporalId,
                sharpeningId, frameGenerationId, shadowSchedulerId, diagnostics);
    }

    private String resolveSharpening(String requestedId, String spatialId, String temporalId, List<String> diagnostics) {
        if ("off".equalsIgnoreCase(requestedId)) return "off";
        SharpeningProvider provider = sharpeners.find(requestedId).orElse(null);
        if (provider == null) {
            diagnostics.add("Sharpening provider '" + requestedId + "' is not registered.");
            return "off";
        }
        if (!provider.info().isAvailable()) {
            diagnostics.add("Sharpening provider '" + requestedId + "' is unavailable: " + provider.info().reason());
            return "off";
        }
        if (!"off".equals(temporalId) && !provider.supportsTemporalUpscaling()) {
            diagnostics.add("Sharpening provider '" + requestedId + "' cannot follow the selected temporal upscaler.");
            return "off";
        }
        if (!"off".equals(spatialId) && !provider.supportsSpatialUpscaling()) {
            diagnostics.add("Sharpening provider '" + requestedId + "' cannot follow the selected spatial upscaler.");
            return "off";
        }
        if ("off".equals(spatialId) && "off".equals(temporalId) && !provider.supportsNativeResolution()) {
            diagnostics.add("Sharpening provider '" + requestedId + "' cannot run at native resolution without an upscaler.");
            return "off";
        }
        return provider.info().id();
    }

    private String resolveBackend(String requestedId, List<String> diagnostics) {
        RendererBackendProvider requested = backends.find(requestedId).orElse(null);
        if (requested != null && requested.info().isAvailable()) return requested.info().id();
        if (requested == null) {
            diagnostics.add("Renderer backend '" + requestedId + "' is not registered; using OpenGL.");
        } else {
            diagnostics.add("Renderer backend '" + requestedId + "' is unavailable: " + requested.info().reason() + " Using OpenGL.");
        }
        RendererBackendProvider fallback = backends.find("opengl").orElseThrow(
                () -> new IllegalStateException("The mandatory OpenGL fallback provider is missing."));
        if (!fallback.info().isAvailable()) {
            throw new IllegalStateException("The mandatory OpenGL fallback provider is not available: " + fallback.info().reason());
        }
        return fallback.info().id();
    }

    private boolean isUsable(UpscalerProvider provider, RendererBackendProvider backend,
                             RenderPipelineRequest request, List<String> diagnostics, String label) {
        if (provider == null) {
            diagnostics.add("Requested " + label + " is not registered; reconstruction is disabled.");
            return false;
        }
        if (!provider.info().isAvailable()) {
            diagnostics.add("Requested " + label + " is unavailable: " + provider.info().reason());
            return false;
        }
        if (!provider.supportsShaderPacks() && request.shaderPackActive()) {
            diagnostics.add("Requested " + label + " does not support the active shader pipeline.");
            return false;
        }
        if (provider.requiresMotionVectors() && !request.motionVectorsAvailable()) {
            diagnostics.add("Requested " + label + " requires motion vectors, but none are available.");
            return false;
        }
        if (provider.requiresDepthBuffer() && !request.depthAvailable()) {
            diagnostics.add("Requested " + label + " requires depth input, but it is unavailable.");
            return false;
        }
        // Backend API compatibility is supplied by the backend provider; legacy OpenGL implementations
        // may only support OPENGL until explicit cross-backend support is proven.
        if (backend.api() == RendererApi.UNKNOWN) {
            diagnostics.add("Selected backend reports an unknown API; " + label + " is disabled for safety.");
            return false;
        }
        if (!provider.supportedRendererApis().contains(backend.api())) {
            diagnostics.add("Requested " + label + " does not support backend API " + backend.api() + ".");
            return false;
        }
        return true;
    }

    private String frameGenerationFailure(FrameGenerationProvider provider, RendererBackendProvider backend,
                                          RenderPipelineRequest request) {
        if (provider == null) return "provider is not registered";
        if (!provider.info().isAvailable()) return provider.info().reason();
        if (provider.requiresMotionVectors() && !request.motionVectorsAvailable()) return "motion vectors are unavailable";
        if (provider.requiresDepthBuffer() && !request.depthAvailable()) return "depth input is unavailable";
        if (provider.requiresOpticalFlow() && !request.opticalFlowAvailable()) return "optical flow is unavailable";
        if (request.shaderPackActive() && !provider.supportsShaderPacks()) return "provider does not support the active shader pipeline";
        if (request.hudExclusionRequired() && !provider.supportsHudExclusion()) return "provider cannot keep HUD/UI out of generated frames";
        if (backend.api() == RendererApi.UNKNOWN) return "renderer API is unknown";
        if (!provider.supportedRendererApis().contains(backend.api())) return "provider does not support backend API " + backend.api();
        return null;
    }
}
