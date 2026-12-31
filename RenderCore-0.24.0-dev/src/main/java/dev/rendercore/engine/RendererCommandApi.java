package dev.rendercore.engine;

/**
 * API exposed to Minecraft and mods for issuing rendering commands.
 *
 * <p>This is deliberately separate from {@link RendererApi}, which describes
 * the GPU execution API. Compatibility layers such as APIRender keep Minecraft
 * on the OpenGL command API while translating execution to Direct3D 12 or Vulkan.</p>
 */
public enum RendererCommandApi {
    OPENGL,
    UNKNOWN
}
