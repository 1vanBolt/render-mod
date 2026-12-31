package dev.rendercore.engine;

import com.mojang.blaze3d.pipeline.RenderTarget;

/**
 * Immutable, frame-scoped view of RenderCore's active world-render targets.
 *
 * Target references are borrowed for the duration of the callback only. Integrations
 * must not resize, destroy, or replace these targets and must restore every GL state
 * they modify before returning.
 */
public record RenderCoreRenderContext(
        long frameIndex,
        RenderTarget nativeTarget,
        RenderTarget worldTarget,
        int nativeWidth,
        int nativeHeight,
        int worldWidth,
        int worldHeight,
        int renderScalePercent
) {
    public RenderCoreRenderContext {
        if (frameIndex < 0) throw new IllegalArgumentException("frameIndex must not be negative");
        if (nativeWidth < 0 || nativeHeight < 0 || worldWidth < 0 || worldHeight < 0) {
            throw new IllegalArgumentException("Render target dimensions must not be negative");
        }
        if (renderScalePercent < 0 || renderScalePercent > 100) {
            throw new IllegalArgumentException("renderScalePercent must be between 0 and 100");
        }
    }
}
