package dev.rendercore.engine;

/** Callback implemented by optional renderer integrations. */
@FunctionalInterface
public interface RenderCoreRenderHook {
    void onRenderPhase(RenderCoreRenderPhase phase, RenderCoreRenderContext context);
}
