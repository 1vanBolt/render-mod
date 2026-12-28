package dev.rendercore.engine;

/**
 * Optional integration entry point for renderer/upscaler modules.
 * Implementations must register metadata and providers only; they must not seize another
 * backend's device, replace Minecraft's window, or run GL calls off the render thread.
 */
public interface RenderCoreIntegration {
    String integrationId();
    void registerProviders(RenderCoreProviderCatalog catalog);
}
