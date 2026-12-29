package dev.rendercore.engine;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.rendercore.RenderCore;
import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.config.UpscalerMode;
import dev.rendercore.compat.iris.IrisDepthAttachmentCompat;
import dev.rendercore.logging.RenderCoreLog;
import dev.rendercore.performance.DynamicResolutionEligibility;
import dev.rendercore.performance.DynamicResolutionRuntime;
import dev.rendercore.temporal.TemporalColorHistory;
import dev.rendercore.temporal.TemporalFrameTracker;
import dev.rendercore.temporal.TemporalInputMonitor;
import dev.rendercore.temporal.TemporalReconstruction;
import dev.rendercore.accessor.MinecraftMainRenderTargetAccess;
import dev.rendercore.accessor.LevelRendererPostChainAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.neoforged.fml.ModList;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * First live RenderCore world-scaling backend for Minecraft 1.21.1.
 *
 * The world pass is rendered into a lower-resolution MainTarget. The original
 * Minecraft target is restored and receives a filtered color blit before the
 * regular GUI/HUD rendering continues at native resolution.
 *
 * The target swap is intentionally scoped to GameRenderer.renderLevel only.
 * If setup/compositing fails, the original target is restored and scaling is
 * disabled for the rest of the session (fail-closed).
 */
public final class WorldRenderScaler {
    private static final String[] CONFLICTING_SCALERS = {
            "renderscale", "resolutioncontrol", "resolutioncontrolplus",
            "resolutioncontrolplusplus", "superresolution"
    };

    private static MainTarget worldTarget;
    private static RenderTarget frameOutputTarget;
    private static boolean active;
    private static boolean failedClosed;
    private static boolean loggedFirstFrame;
    private static boolean warnedConflict;
    private static boolean warnedIrisDepthFallback;
    private static boolean warnedTransparencyFallback;
    private static boolean warnedDepthCopyFailure;
    private static boolean warnedStencilScale;
    private static boolean warnedPreexistingGlErrors;
    private static int targetWidth = -1;
    private static int targetHeight = -1;
    private static int targetScale = -1;

    private WorldRenderScaler() {
    }

    /**
     * Whether the live world scaler can currently consume a dynamic scale.
     * Keep the controller at its configured base while another scaler owns the
     * target, an earlier render failure disabled scaling, Iris is not ready,
     * or vanilla Fabulous transparency owns a captured main-target chain.
     */
    public static boolean isDynamicResolutionAvailable() {
        // Avoid reflective Iris checks once a cheaper prerequisite already blocks scaling.
        if (failedClosed || hasConflictingScaler()) return false;

        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget output = minecraft.getMainRenderTarget();
        boolean mainTargetAvailable = output != null && output.width > 0 && output.height > 0;
        boolean transparencyChainActive = minecraft.level != null
                && ((LevelRendererPostChainAccess) minecraft.levelRenderer)
                        .rendercore$getTransparencyChain() != null;
        if (!mainTargetAvailable || transparencyChainActive) return false;

        return DynamicResolutionEligibility.isAvailable(
                true, true,
                !IrisDepthAttachmentCompat.shouldSkipWorldScaling(),
                true, true);
    }

    /** Called at GameRenderer.renderLevel HEAD. */
    public static void beginWorldPass() {
        Minecraft minecraft = Minecraft.getInstance();
        RenderCoreConfig config = RenderCoreConfig.get();
        int scale = DynamicResolutionRuntime.effectiveScale();

        // Recovery must run before native/disabled-mode early returns too: a prior
        // failed compositor may have left the scaled target installed as main.
        if (!recoverPendingMainTarget(minecraft)) {
            GpuPassTimer.updatePipeline("INACTIVE / NATIVE TARGET RECOVERY FAILED");
            return;
        }

        if (!config.isEnabled() || minecraft.level == null || scale >= 100
                || (config.getUpscalerMode() == UpscalerMode.NATIVE && !config.isTemporalReconstructionEnabled())) {
            GpuPassTimer.updatePipeline("NATIVE / UPSCALER INACTIVE");
            if (active) endWorldPass();
            // Keep auxiliary outline rendering at native resolution when the world pass is native.
            if (minecraft.level != null) {
                RenderTarget nativeTarget = minecraft.getMainRenderTarget();
                if (nativeTarget != null) {
                    resizeEntityOutlineTarget(minecraft, nativeTarget.width, nativeTarget.height);
                    nativeTarget.bindWrite(true);
                }
            }
            // A temporary 100% scale can be the controller's fail-closed reset,
            // not an explicit user request to retry a failed render path.
            boolean nativeUpscalerPath = config.getUpscalerMode() == UpscalerMode.NATIVE
                    && !config.isTemporalReconstructionEnabled();
            if (DynamicResolutionEligibility.shouldClearFailedClosed(
                    config.isEnabled(), config.isDynamicResolution(),
                    nativeUpscalerPath, scale >= 100)) {
                failedClosed = false;
            }
            return;
        }
        if (failedClosed) {
            GpuPassTimer.updatePipeline("INACTIVE / SCALER FAILED CLOSED");
            return;
        }
        if (IrisDepthAttachmentCompat.shouldSkipWorldScaling()) {
            GpuPassTimer.updatePipeline("NATIVE / IRIS DEPTH ATTACHMENT ADAPTER NOT READY");
            if (!warnedIrisDepthFallback) {
                warnedIrisDepthFallback = true;
                RenderCoreLog.warn("World scaling skipped while an Iris shader pack is active because the Iris depth-attachment compatibility hook has not verified its target layout. Native rendering remains active.");
            }
            return;
        }
        warnedIrisDepthFallback = false;
        if (hasConflictingScaler()) {
            GpuPassTimer.updatePipeline("INACTIVE / OTHER SCALER DETECTED");
            if (!warnedConflict) {
                warnedConflict = true;
                RenderCoreLog.warn("World scaling skipped: another resolution-scaling mod is loaded. Native rendering remains active.");
            }
            return;
        }

        RenderTarget output = minecraft.getMainRenderTarget();
        if (output == null || output.width < 1 || output.height < 1) return;

        // Vanilla Fabulous transparency owns a PostChain that captures the main
        // RenderTarget in its passes. A per-frame main-target swap cannot redirect
        // those already-created pass references safely, so preserve the vanilla
        // pipeline at native resolution instead of producing an incomplete upscale.
        if (((LevelRendererPostChainAccess) minecraft.levelRenderer).rendercore$getTransparencyChain() != null) {
            GpuPassTimer.updatePipeline("NATIVE / VANILLA TRANSPARENCY CHAIN");
            resizeEntityOutlineTarget(minecraft, output.width, output.height);
            output.bindWrite(true);
            if (!warnedTransparencyFallback) {
                warnedTransparencyFallback = true;
                RenderCoreLog.warn("World scaling skipped while the vanilla Fabulous transparency chain is active; native rendering is preserved for transparent terrain, particles, clouds and weather.");
            }
            return;
        }
        warnedTransparencyFallback = false;

        int width = scaledDimension(output.width, scale);
        int height = scaledDimension(output.height, scale);

        try {
            if (worldTarget == null) {
                worldTarget = new MainTarget(width, height);
                targetWidth = width;
                targetHeight = height;
                targetScale = scale;
                RenderCoreLog.info("World target allocated | native=" + output.width + "x" + output.height
                        + " | scaled=" + width + "x" + height + " | scale=" + scale + "%");
            } else if (width != targetWidth || height != targetHeight) {
                worldTarget.resize(width, height, true);
                targetWidth = width;
                targetHeight = height;
                targetScale = scale;
                RenderCoreLog.info("World target resized | native=" + output.width + "x" + output.height
                        + " | scaled=" + width + "x" + height + " | scale=" + scale + "%");
            } else if (scale != targetScale) {
                targetScale = scale;
            }

            // Preserve the entity-outline auxiliary target at the same resolution as the world pass.
            resizeEntityOutlineTarget(minecraft, width, height);

            // Preserve a stencil-capable target if a shader/mod enabled stencil on the main target.
            if (output.isStencilEnabled() && !worldTarget.isStencilEnabled()) {
                worldTarget.enableStencil();
            }

            frameOutputTarget = output;
            ((MinecraftMainRenderTargetAccess) minecraft).rendercore$setMainRenderTarget(worldTarget);
            worldTarget.setFilterMode(GL11.GL_LINEAR);
            worldTarget.bindWrite(true);
            active = true;

            if (!loggedFirstFrame) {
                loggedFirstFrame = true;
                RenderCore.LOGGER.info("Live world scaling active: {}x{} -> {}x{} ({}%); GUI/HUD stays native.",
                        output.width, output.height, width, height, scale);
                RenderCoreLog.info("Live world scaling active | native=" + output.width + "x" + output.height
                        + " | world=" + width + "x" + height + " | scale=" + scale
                        + "% | requested-upscaler=" + config.getUpscalerMode() + " | guiHud=native");
            }

        } catch (RuntimeException exception) {
            failAndRestore(minecraft, output, "Could not prepare the scaled world target", exception);
        }
    }

    private static boolean recoverPendingMainTarget(Minecraft minecraft) {
        if (active || frameOutputTarget == null) return true;
        RenderTarget current = minecraft.getMainRenderTarget();
        try {
            if (current == worldTarget) {
                TemporalInputMonitor.invalidateHistory("recovered an interrupted world-target swap");
                restoreMainTarget(minecraft, frameOutputTarget);
                current = frameOutputTarget;
            }
            if (current == null) {
                throw new IllegalStateException("Minecraft has no main render target while recovering an interrupted world-target swap");
            }
            // The game may have replaced its main target during resize/reload while
            // RenderCore still held the previous output handle. Bind the target that
            // Minecraft actually references before discarding the recovery lease;
            // otherwise the GL draw binding could still point at the obsolete world FBO.
            current.bindWrite(true);
            frameOutputTarget = null;
            return true;
        } catch (RuntimeException exception) {
            failedClosed = true;
            RenderCoreLog.error("Could not recover Minecraft's native main target before entering the next render pass.", exception);
            return false;
        }
    }

    /** Rebinds the scaled world target before the first-person hand is drawn. */
    public static void bindWorldTargetForHand() {
        if (!active || worldTarget == null) return;
        try {
            worldTarget.bindWrite(true);
        } catch (RuntimeException exception) {
            Minecraft minecraft = Minecraft.getInstance();
            failAndRestore(minecraft, frameOutputTarget, "Could not rebind the scaled target before hand rendering", exception);
        }
    }

    /** Called at GameRenderer.renderLevel RETURN. */
    public static void endWorldPass() {
        if (!active) return;

        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget output = frameOutputTarget;
        active = false;
        if (output == null || worldTarget == null) {
            failedClosed = true;
            TemporalInputMonitor.invalidateHistory("world pass lost its output target");
            RenderCoreLog.error("World scaling lost its output target; disabling scaling for this session.", null);
            frameOutputTarget = null;
            return;
        }

        boolean nativeTargetRestored = false;
        try {
            // Store the completed scaled world color+depth before the temporal/spatial composite.
            TemporalInputMonitor.captureFrameHistory(worldTarget);
            // Restore Minecraft's native target first; compositors write into this target.
            restoreMainTarget(minecraft, output);
            output.bindWrite(true);
            nativeTargetRestored = true;
            RenderCoreConfig config = RenderCoreConfig.get();
            boolean composited = false;
            if (config.isTemporalReconstructionEnabled()) {
                TemporalFrameTracker.Snapshot temporalSnapshot = TemporalInputMonitor.snapshot();
                composited = TemporalReconstruction.blit(worldTarget, output, temporalSnapshot,
                        TemporalColorHistory.previousTextureIdForLatestCapture(),
                        TemporalColorHistory.previousDepthTextureIdForLatestCapture(),
                        config.getTemporalHistoryWeight(), 10, config.isTemporalStabilityGuardEnabled(),
                        config.getMotionVectorDebugMode(), config.isTemporalOpticalFlowEnabled());
            }
            if (!composited) {
                composited = SpatialUpscaler.blit(worldTarget, output,
                        config.getUpscalerMode(), config.getSharpeningMode(),
                        config.getSharpness(), config.getRcasDenoise());
            }
            if (!composited) {
                composited = blitLinearFallback(worldTarget, output);
                if (composited) {
                    RenderCoreLog.warn("Temporal/spatial shader pass unavailable for this frame; completed a direct GPU blit to the native output target.");
                } else {
                    throw new IllegalStateException("All world compositors failed; native output target was not updated");
                }
            }
            if (composited) {
                // Every compositor, including the direct-blit fallback, writes color
                // independently from depth. Keep depth handling in one validated path.
                copyDepthStencilAttachments(worldTarget, output);
            }
        } catch (RuntimeException exception) {
            failedClosed = true;
            TemporalInputMonitor.invalidateHistory("world compositor failed");
            RenderCore.LOGGER.error("RenderCore world upscaling failed; restoring native rendering.", exception);
            RenderCoreLog.error("World upscaling/composite failed; native rendering restored and scaling disabled for this session.", exception);
            try {
                restoreMainTarget(minecraft, output);
                resizeEntityOutlineTarget(minecraft, output.width, output.height);
                output.bindWrite(true);
                nativeTargetRestored = true;
            } catch (RuntimeException restoreException) {
                RenderCoreLog.error("Failed to restore Minecraft's original render target after a composite error.", restoreException);
            }
        } finally {
            // Retain the native target handle if restoration failed so the next
            // frame or renderer shutdown can retry instead of destroying a target
            // that Minecraft may still reference.
            if (nativeTargetRestored) frameOutputTarget = null;
        }
    }


    /**
     * Restores the native target when the wrapped Minecraft world-render method
     * exits exceptionally. The incomplete frame is deliberately not composited.
     */
    public static void abortWorldPass() {
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget output = frameOutputTarget;
        boolean wasActive = active;
        active = false;
        if (wasActive) {
            failedClosed = true;
            TemporalInputMonitor.invalidateHistory("world pass exited exceptionally");
        }

        // Keep restoration steps independent: resizing a post chain can itself fail
        // after RenderTarget.resize() has rebound framebuffer 0.
        boolean nativeTargetRestored = output == null && minecraft.getMainRenderTarget() != worldTarget;
        if (output != null) {
            try {
                restoreMainTarget(minecraft, output);
                nativeTargetRestored = true;
            } catch (RuntimeException exception) {
                RenderCoreLog.error("Failed to restore Minecraft's main-target reference after an exceptional world-render exit.", exception);
            }
            try {
                resizeEntityOutlineTarget(minecraft, output.width, output.height);
            } catch (RuntimeException exception) {
                RenderCoreLog.error("Failed to restore native entity-outline target dimensions after an exceptional world-render exit.", exception);
            }
        }

        RenderTarget nativeTarget = output != null ? output : minecraft.getMainRenderTarget();
        if (nativeTarget != null) {
            try {
                nativeTarget.bindWrite(true);
            } catch (RuntimeException exception) {
                nativeTargetRestored = false;
                RenderCoreLog.error("Failed to bind the native output after an exceptional world-render exit.", exception);
            }
        }

        // Preserve the recovery handle whenever either target-reference restoration
        // or the native framebuffer bind failed; close()/the next frame can retry.
        frameOutputTarget = nativeTargetRestored ? null : output;
        if (wasActive) {
            RenderCoreLog.warn("Minecraft world rendering exited exceptionally; RenderCore restored native rendering and disabled scaling for this session.");
        }
    }

    /**
     * Last-resort compositor that copies the completed world target directly into
     * Minecraft's native target. Unlike RenderTarget.blitToScreen(), this explicitly
     * targets the game's main FBO, so the subsequent HUD/GUI pass stays on the same
     * output surface. Color is filtered linearly; depth and compatible stencil
     * attachments are copied with nearest sampling.
     */
    private static boolean blitLinearFallback(RenderTarget source, RenderTarget output) {
        if (source == null || output == null || source.width <= 0 || source.height <= 0
                || output.width <= 0 || output.height <= 0) return false;

        int oldReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldReadBuffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        int oldDrawBuffer = GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
        int sourceReadBuffer = readBufferForFramebuffer(source.frameBufferId);
        int outputDrawBuffer = drawBufferForFramebuffer(output.frameBufferId);
        boolean oldScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            logPreexistingGlErrors("direct compositor");
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, output.frameBufferId);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);

            int readStatus = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
            int drawStatus = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            if (readStatus != GL30.GL_FRAMEBUFFER_COMPLETE || drawStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                RenderCoreLog.error("Direct compositor rejected incomplete framebuffer(s) | read=0x"
                        + Integer.toHexString(readStatus) + " | draw=0x" + Integer.toHexString(drawStatus), null);
                return false;
            }

            String setupErrors = drainGlErrors();
            if (!setupErrors.isEmpty()) {
                RenderCoreLog.error("Direct compositor framebuffer setup produced OpenGL error(s): " + setupErrors, null);
                return false;
            }
            GL30.glBlitFramebuffer(0, 0, source.width, source.height,
                    0, 0, output.width, output.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            String colorErrors = drainGlErrors();
            if (!colorErrors.isEmpty()) {
                RenderCoreLog.error("Direct color blit failed with OpenGL error(s): " + colorErrors, null);
                return false;
            }

            // Depth/stencil are handled by copyDepthStencilAttachments() after
            // this color fallback returns. Keeping attachment handling centralized
            // avoids issuing invalid scaled depth/stencil blits here.
            RenderCoreLog.info("Direct native-target color blit complete | source=" + source.width + "x" + source.height
                    + " | output=" + output.width + "x" + output.height + " | color=linear | depth/stencil=centralized");
            return true;
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Direct GPU blit fallback failed.", exception);
            return false;
        } finally {
            GlStateRestore restore = new GlStateRestore();
            // Read/draw buffer selection is persistent state on each FBO, not
            // merely part of the current binding. Restore the touched targets
            // before restoring whichever FBOs were bound on entry.
            restore.attempt(() -> {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
                GL11.glReadBuffer(sourceReadBuffer);
            });
            restore.attempt(() -> {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, output.frameBufferId);
                GL11.glDrawBuffer(outputDrawBuffer);
            });
            restore.attempt(() -> GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldReadFramebuffer));
            restore.attempt(() -> GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDrawFramebuffer));
            restore.attempt(() -> {
                if (oldScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
                else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            });
            restore.finish();
        }
    }

    private static int readBufferForFramebuffer(int framebuffer) {
        int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            return GL11.glGetInteger(GL11.GL_READ_BUFFER);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        }
    }

    private static int drawBufferForFramebuffer(int framebuffer) {
        int previous = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            return GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previous);
        }
    }

    /**
     * Copies the world pass depth/stencil attachments after a shader compositor.
     * Spatial and temporal fullscreen shaders only write color, so without this
     * copy the native output retains stale depth from the previous frame.
     */
    private static void copyDepthStencilAttachments(RenderTarget source, RenderTarget output) {
        if (source == null || output == null || source.width <= 0 || source.height <= 0
                || output.width <= 0 || output.height <= 0) return;
        if (source.getDepthTextureId() <= 0 || output.getDepthTextureId() <= 0) {
            warnDepthCopyFailure("depth attachment copy skipped because a depth texture is unavailable");
            return;
        }

        // OpenGL only permits depth/stencil framebuffer blits when source and
        // destination rectangles have identical dimensions. Color compositing
        // scales the world image, so resolve depth with a nearest-sample shader.
        if (source.width != output.width || source.height != output.height) {
            if (!DepthAttachmentUpscaler.copyScaledDepth(source, output)) {
                warnDepthCopyFailure("scaled depth resolve could not be completed");
            }
            if (source.isStencilEnabled() && output.isStencilEnabled() && !warnedStencilScale) {
                warnedStencilScale = true;
                RenderCoreLog.warn("Stencil was not resampled from the scaled world target: OpenGL 3.3 has no portable fragment output for arbitrary stencil values. Color and depth remain composited; stencil-dependent later passes may be limited.");
            }
            return;
        }

        int oldReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean oldScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            logPreexistingGlErrors("depth/stencil preservation");
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, output.frameBufferId);

            int readStatus = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
            int drawStatus = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            if (readStatus != GL30.GL_FRAMEBUFFER_COMPLETE || drawStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                warnDepthCopyFailure("depth/stencil copy skipped because a framebuffer is incomplete");
                return;
            }

            String setupErrors = drainGlErrors();
            if (!setupErrors.isEmpty()) {
                warnDepthCopyFailure("depth/stencil framebuffer setup produced OpenGL error(s): " + setupErrors);
                return;
            }
            GL30.glBlitFramebuffer(0, 0, source.width, source.height,
                    0, 0, output.width, output.height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            String depthErrors = drainGlErrors();
            if (!depthErrors.isEmpty()) {
                warnDepthCopyFailure("depth copy failed with OpenGL error(s): " + depthErrors);
                return;
            }

            if (source.isStencilEnabled() && output.isStencilEnabled()) {
                GL30.glBlitFramebuffer(0, 0, source.width, source.height,
                        0, 0, output.width, output.height, GL11.GL_STENCIL_BUFFER_BIT, GL11.GL_NEAREST);
                String stencilErrors = drainGlErrors();
                if (!stencilErrors.isEmpty()) {
                    warnDepthCopyFailure("stencil copy failed with OpenGL error(s): " + stencilErrors);
                }
            }
        } catch (RuntimeException exception) {
            warnDepthCopyFailure("depth/stencil attachment copy failed: " + exception.getMessage());
        } finally {
            GlStateRestore restore = new GlStateRestore();
            // This depth/stencil-only path never changes color read/draw buffer
            // selection, so restoring the previous framebuffer bindings is enough.
            restore.attempt(() -> GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldReadFramebuffer));
            restore.attempt(() -> GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDrawFramebuffer));
            restore.attempt(() -> {
                if (oldScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
                else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            });
            restore.finish();
        }
    }

    private static void logPreexistingGlErrors(String stage) {
        if (!RenderCoreConfig.get().isVerboseDiagnostics()) return;
        String errors = drainGlErrors();
        if (!errors.isEmpty() && !warnedPreexistingGlErrors) {
            warnedPreexistingGlErrors = true;
            RenderCoreLog.warn("Pre-existing OpenGL error(s) before " + stage + " were cleared to isolate compositor errors: " + errors);
        }
    }

    private static String drainGlErrors() {
        // glGetError consumes the context-wide error queue shared by every mod.
        // Only poll it when the user explicitly enables verbose diagnostics.
        if (!RenderCoreConfig.get().isVerboseDiagnostics()) return "";
        StringBuilder errors = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            int error = GL11.glGetError();
            if (error == GL11.GL_NO_ERROR) break;
            if (!errors.isEmpty()) errors.append(", ");
            errors.append("0x").append(Integer.toHexString(error));
        }
        return errors.toString();
    }

    private static void warnDepthCopyFailure(String reason) {
        if (warnedDepthCopyFailure) return;
        warnedDepthCopyFailure = true;
        RenderCoreLog.warn("World color was composited, but native depth/stencil preservation is unavailable: " + reason + ".");
    }

    /** A compact status string for diagnostics and logs. */
    public static String status() {
        if (failedClosed) return "disabled after render error";
        if (active) return "active";
        if (worldTarget != null) return "ready " + targetWidth + "x" + targetHeight + " @ " + targetScale + "%";
        return "waiting";
    }

    /** Releases GPU resources if the client renderer is closing. */
    public static void close() {
        DynamicResolutionRuntime.reset();
        Minecraft minecraft = Minecraft.getInstance();
        if (worldTarget != null && frameOutputTarget != null) {
            try {
                if (active || minecraft.getMainRenderTarget() == worldTarget) {
                    restoreMainTarget(minecraft, frameOutputTarget);
                }
                // Retry the native framebuffer bind only if Minecraft still uses
                // this saved target; do not bind an obsolete target after replacement.
                if (minecraft.getMainRenderTarget() == frameOutputTarget) {
                    frameOutputTarget.bindWrite(true);
                }
            } catch (RuntimeException exception) {
                RenderCoreLog.error("Could not restore the native output target while closing the world scaler.", exception);
            }
        }
        boolean mainTargetReleased = minecraft.getMainRenderTarget() != worldTarget;

        // Every owner is closed independently. A failure in one GL subsystem must not
        // prevent the remaining query pools, temporal passes, or render targets from
        // releasing their resources.
        try {
            // Temporal-only pipelines can allocate timer queries without initializing SpatialUpscaler.
            GpuPassTimer.close();
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Failed to release GPU pass timer queries cleanly.", exception);
        }
        try {
            DepthAttachmentUpscaler.close();
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Failed to release scaled depth resolve resources cleanly.", exception);
        }
        try {
            TemporalColorHistory.close();
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Failed to release temporal color-history resources cleanly.", exception);
        }
        try {
            TemporalReconstruction.close();
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Failed to release temporal reconstruction and motion-pass resources cleanly.", exception);
        }
        try {
            SpatialUpscaler.close();
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Failed to release spatial upscaler GPU resources cleanly.", exception);
        }
        if (worldTarget != null && mainTargetReleased) {
            try {
                worldTarget.destroyBuffers();
            } catch (RuntimeException exception) {
                RenderCoreLog.error("Failed to release the scaled world target cleanly.", exception);
            }
        } else if (worldTarget != null) {
            // Never delete GL buffers while Minecraft still holds this target as
            // its main render target. The context teardown will reclaim them.
            RenderCoreLog.error("Scaled world target was retained because Minecraft still references it during renderer shutdown.", null);
        }

        worldTarget = null;
        frameOutputTarget = null;
        active = false;
        failedClosed = false;
        loggedFirstFrame = false;
        warnedConflict = false;
        warnedIrisDepthFallback = false;
        warnedTransparencyFallback = false;
        warnedDepthCopyFailure = false;
        warnedStencilScale = false;
        warnedPreexistingGlErrors = false;
        targetWidth = targetHeight = targetScale = -1;
    }

    private static int scaledDimension(int nativeSize, int scale) {
        return Math.max(1, Math.round(nativeSize * Math.max(25, Math.min(100, scale)) / 100.0f));
    }

    private static void resizeEntityOutlineTarget(Minecraft minecraft, int width, int height) {
        RenderTarget outlineTarget = minecraft.levelRenderer.entityTarget();
        if (outlineTarget == null || outlineTarget == minecraft.getMainRenderTarget()
                || (outlineTarget.width == width && outlineTarget.height == height)) {
            return;
        }

        // The entity-outline PostChain owns both "swap" and "final" full-sized targets.
        // Resizing only entityTarget() leaves the intermediate blur target at the old
        // resolution, producing mismatched post-process passes.
        PostChain entityEffect = ((LevelRendererPostChainAccess) minecraft.levelRenderer).rendercore$getEntityEffect();
        if (entityEffect != null) {
            entityEffect.resize(width, height);
            RenderCoreLog.debug("Entity-outline post chain resized | " + width + "x" + height, true);
        } else {
            // Defensive fallback for unusual modded LevelRenderer states.
            outlineTarget.resize(width, height, true);
            RenderCoreLog.debug("Entity-outline target resized without post chain | " + width + "x" + height, true);
        }
    }

    private static void restoreMainTarget(Minecraft minecraft, RenderTarget output) {
        ((MinecraftMainRenderTargetAccess) minecraft).rendercore$setMainRenderTarget(output);
    }

    private static boolean hasConflictingScaler() {
        for (String id : CONFLICTING_SCALERS) {
            if (ModList.get().isLoaded(id)) return true;
        }
        return false;
    }

    private static void failAndRestore(Minecraft minecraft, RenderTarget output, String reason, RuntimeException exception) {
        failedClosed = true;
        active = false;
        TemporalInputMonitor.invalidateHistory("scaled world target setup failed");
        boolean nativeTargetRestored = output == null && minecraft.getMainRenderTarget() != worldTarget;
        if (output != null) {
            try {
                restoreMainTarget(minecraft, output);
                output.bindWrite(true);
                resizeEntityOutlineTarget(minecraft, output.width, output.height);
                output.bindWrite(true);
                nativeTargetRestored = true;
            } catch (RuntimeException restoreException) {
                exception.addSuppressed(restoreException);
            }
        }
        // Keep the output handle if any restoration step failed; shutdown or the
        // next render invocation can retry before worldTarget is destroyed.
        frameOutputTarget = nativeTargetRestored ? null : output;
        RenderCore.LOGGER.error("{}; native rendering remains selected.", reason, exception);
        RenderCoreLog.error(reason + "; scaling disabled for this session and native render target restored where possible.", exception);
    }
}
