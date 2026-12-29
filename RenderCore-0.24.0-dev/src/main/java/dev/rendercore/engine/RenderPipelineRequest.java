package dev.rendercore.engine;

/** Immutable request for a compatible render pipeline. Provider IDs are stable config values. */
public record RenderPipelineRequest(
        String rendererBackendId,
        String spatialUpscalerId,
        String temporalUpscalerId,
        String sharpeningProviderId,
        String frameGenerationProviderId,
        String shadowSchedulerId,
        boolean shaderPackActive,
        boolean motionVectorsAvailable,
        boolean depthAvailable,
        boolean opticalFlowAvailable,
        boolean hudExclusionRequired) {

    public RenderPipelineRequest {
        rendererBackendId = normalize(rendererBackendId, "opengl");
        spatialUpscalerId = normalize(spatialUpscalerId, "off");
        temporalUpscalerId = normalize(temporalUpscalerId, "off");
        sharpeningProviderId = normalize(sharpeningProviderId, "off");
        frameGenerationProviderId = normalize(frameGenerationProviderId, "off");
        shadowSchedulerId = normalize(shadowSchedulerId, "off");
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
