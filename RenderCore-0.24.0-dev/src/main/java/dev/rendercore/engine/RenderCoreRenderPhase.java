package dev.rendercore.engine;

/**
 * Stable lifecycle boundaries exposed to optional renderer integrations.
 *
 * Hooks run synchronously on Minecraft's render thread. They must not block,
 * call GL from worker threads, or retain frame-local RenderTarget references.
 */
public enum RenderCoreRenderPhase {
    /** The scaled target is bound and the original world-render invocation is about to run. */
    WORLD_PASS_BEGIN,
    /** Minecraft's native target has been restored; the completed world target is ready to composite. */
    BEFORE_COMPOSITE,
    /** Color and supported depth attachments have been copied to the native output. */
    AFTER_COMPOSITE,
    /** The world pass or its compositor failed; native-target restoration was attempted. */
    WORLD_PASS_ABORT
}
