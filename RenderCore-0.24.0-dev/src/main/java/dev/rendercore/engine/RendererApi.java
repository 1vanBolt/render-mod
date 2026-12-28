package dev.rendercore.engine;

/** Graphics API used by a renderer backend. */
public enum RendererApi {
    OPENGL,
    DIRECT3D12,
    VULKAN,
    UNKNOWN
}
