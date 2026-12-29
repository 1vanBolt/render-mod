package dev.rendercore.engine;

import java.util.List;

/** Resolved, fail-safe pipeline selection. A disabled feature is represented by the ID "off". */
public record RenderPipelineResolution(
        String rendererBackendId,
        String spatialUpscalerId,
        String temporalUpscalerId,
        String sharpeningProviderId,
        String frameGenerationProviderId,
        String shadowSchedulerId,
        List<String> diagnostics) {

    public RenderPipelineResolution {
        diagnostics = List.copyOf(diagnostics == null ? List.of() : diagnostics);
    }
}
