package dev.rendercore.temporal;

import dev.rendercore.engine.GlResourceCleanup;
import dev.rendercore.engine.GlStateRestore;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.rendercore.engine.GpuPassTimer;
import dev.rendercore.logging.RenderCoreLog;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * GPU-only ping-pong history for the completed world color and depth targets.
 * Color and depth are stored in the same pair of FBOs so their frame indices
 * cannot drift apart. No texture data is read back to the CPU.
 *
 * This is an input bridge for RenderCore's experimental camera-reprojection
 * resolve. It is not an AMD FSR 2/3 implementation.
 */
public final class TemporalColorHistory {
    private static final int BUFFER_COUNT = 2;
    private static final int GL_DEPTH_ATTACHMENT = 0x8D00;
    private static final int GL_DEPTH_COMPONENT = 0x1902;
    private static final int GL_DEPTH_COMPONENT16 = 0x81A5;
    private static final int GL_DEPTH_COMPONENT24 = 0x81A6;
    private static final int GL_DEPTH_COMPONENT32 = 0x81A7;
    private static final int GL_DEPTH_COMPONENT32F = 0x8CAC;
    private static final int GL_DEPTH24_STENCIL8 = 0x88F0;
    private static final int GL_DEPTH32F_STENCIL8 = 0x8CAD;
    private static final int GL_DEPTH_STENCIL = 0x84F9;
    private static final int GL_STENCIL_ATTACHMENT = 0x8D20;
    private static final int GL_UNSIGNED_INT_24_8 = 0x84FA;
    private static final int GL_FLOAT_32_UNSIGNED_INT_24_8_REV = 0x8DAD;
    private static final int GL_DEPTH_BUFFER_BIT = 0x00000100;

    private static int sourceFramebuffer;
    private static final int[] historyFramebuffers = new int[BUFFER_COUNT];
    private static final int[] historyTextures = new int[BUFFER_COUNT];
    private static final int[] historyDepthTextures = new int[BUFFER_COUNT];
    private static int width;
    private static int height;
    private static int internalFormat;
    private static int depthInternalFormat;
    private static int latestIndex = -1;
    private static String dimension = "";
    private static boolean allocationLogged;
    private static long captureCount;
    private static long failureCount;
    private static String lastStatus = "disabled";
    private static boolean lastPreviousFrameValid;
    private static boolean captureFailedClosed;
    private static String captureFailureReason = "";
    private static int lastPreviousTextureId;
    private static int lastPreviousDepthTextureId;

    private TemporalColorHistory() { }

    public record CaptureResult(
            boolean captured,
            boolean previousFrameValid,
            int sourceTextureId,
            int sourceDepthTextureId,
            int previousTextureId,
            int previousDepthTextureId,
            int capturedHistoryTextureId,
            int capturedHistoryDepthTextureId,
            String status) { }

    /** Copies a completed color/depth pair and returns the previous pair before replacing it. */
    public static CaptureResult capture(int sourceColorTexture, int sourceDepthTexture,
                                        int frameWidth, int frameHeight, String frameDimension) {
        RenderSystem.assertOnRenderThread();
        TemporalGlErrors.logAndClearPending("temporal history capture");
        if (captureFailedClosed) {
            // Keep the failure status stable so the monitor can deduplicate it.
            lastStatus = captureFailureReason + " | capture disabled until re-enabled";
            return failedResult(lastStatus);
        }
        if (sourceColorTexture <= 0 || sourceDepthTexture <= 0 || frameWidth <= 0 || frameHeight <= 0) {
            return failClosedResult("invalid color/depth texture or dimensions");
        }

        String safeDimension = frameDimension == null ? "unknown" : frameDimension;
        int sourceFormat = queryTextureInternalFormat(sourceColorTexture);
        if (sourceFormat == 0) return failClosedResult("unsupported source color texture internal format");
        int sourceDepthFormat = normalizeDepthFormat(queryTextureInternalFormat(sourceDepthTexture));
        if (sourceDepthFormat == 0) {
            return failClosedResult("unsupported source depth texture internal format");
        }
        String queryErrors = TemporalGlErrors.drain();
        if (!queryErrors.isEmpty()) {
            return failClosedResult("OpenGL texture-format query failed: " + queryErrors);
        }

        if (!isAllocatedFor(frameWidth, frameHeight, safeDimension, sourceFormat, sourceDepthFormat)) {
            if (!allocate(frameWidth, frameHeight, safeDimension, sourceFormat, sourceDepthFormat)) {
                return failClosedResult("history framebuffer allocation failed");
            }
        }

        for (int i = 0; i < BUFFER_COUNT; i++) {
            if (sourceColorTexture == historyTextures[i] || sourceDepthTexture == historyDepthTextures[i]) {
                return failClosedResult("source/history feedback hazard");
            }
        }

        int previousTexture = latestIndex >= 0 ? historyTextures[latestIndex] : 0;
        int previousDepthTexture = latestIndex >= 0 ? historyDepthTextures[latestIndex] : 0;
        boolean previousValid = previousTexture > 0 && previousDepthTexture > 0;
        int writeIndex = latestIndex < 0 ? 0 : 1 - latestIndex;

        int oldReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldReadBuffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        int oldDrawBuffer = GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
        boolean oldScissorEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean oldFramebufferSrgbEnabled = GL11.glIsEnabled(GL30.GL_FRAMEBUFFER_SRGB);
        boolean timerStarted = false;
        boolean copied = false;
        RuntimeException copyFailure = null;
        String copyFailureMessage = null;

        try {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);

            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sourceFramebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, sourceColorTexture, 0);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                    GL11.GL_TEXTURE_2D, sourceDepthTexture, 0);
            if (isPackedDepthStencil(sourceDepthFormat)) {
                GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL_STENCIL_ATTACHMENT,
                        GL11.GL_TEXTURE_2D, sourceDepthTexture, 0);
            }
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            int sourceStatus = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
            if (sourceStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("source color/depth framebuffer incomplete: 0x"
                        + Integer.toHexString(sourceStatus));
            }

            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, historyFramebuffers[writeIndex]);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            int destinationStatus = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            if (destinationStatus != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("history color/depth framebuffer incomplete: 0x"
                        + Integer.toHexString(destinationStatus));
            }

            TemporalGlErrors.check("temporal history framebuffer setup");
            timerStarted = GpuPassTimer.begin(GpuPassTimer.Pass.TEMPORAL_HISTORY_COPY);
            // Keep color and depth blits separate. OpenGL validates their format
            // compatibility independently; combining the masks obscures which
            // attachment caused GL_INVALID_OPERATION on drivers with strict depth rules.
            GL30.glBlitFramebuffer(0, 0, frameWidth, frameHeight,
                    0, 0, frameWidth, frameHeight, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            TemporalGlErrors.check("temporal color history blit");

            GL30.glBlitFramebuffer(0, 0, frameWidth, frameHeight,
                    0, 0, frameWidth, frameHeight, GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            TemporalGlErrors.check("temporal depth history blit");
            copied = true;
        } catch (RuntimeException exception) {
            failureCount++;
            copyFailure = exception;
            copyFailureMessage = "OpenGL color/depth copy failed: " + exception.getClass().getSimpleName()
                    + (exception.getMessage() == null ? "" : " (" + exception.getMessage() + ")")
                    + " | color-format=0x" + Integer.toHexString(sourceFormat)
                    + " | depth-format=0x" + Integer.toHexString(sourceDepthFormat)
                    + " | size=" + frameWidth + "x" + frameHeight;
        } finally {
            GlStateRestore restore = new GlStateRestore();
            if (timerStarted) restore.attempt(GpuPassTimer::end);
            restore.attempt(() -> {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldReadFramebuffer);
                GL11.glReadBuffer(oldReadBuffer);
            });
            restore.attempt(() -> {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDrawFramebuffer);
                GL11.glDrawBuffer(oldDrawBuffer);
            });
            restore.attempt(() -> {
                if (oldScissorEnabled) GL11.glEnable(GL11.GL_SCISSOR_TEST);
                else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            });
            restore.attempt(() -> {
                if (oldFramebufferSrgbEnabled) GL11.glEnable(GL30.GL_FRAMEBUFFER_SRGB);
                else GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);
            });
            restore.attempt(() -> TemporalGlErrors.logAndClearPending("temporal history state restore"));
            restore.finish();
        }

        if (copyFailure != null) {
            captureFailedClosed = true;
            captureFailureReason = copyFailureMessage;
            RenderCoreLog.error("Temporal color/depth history copy failed; capture is disabled for this session to prevent a per-frame retry loop.", copyFailure);
            destroyResources(false);
            lastStatus = copyFailureMessage + " | capture disabled until re-enabled";
            return failedResult(lastStatus);
        }
        if (!copied) return failedResult(lastStatus);

        latestIndex = writeIndex;
        captureCount++;
        lastStatus = previousValid ? "captured; previous color/depth pair available" : "captured; history warming up";
        lastPreviousFrameValid = previousValid;
        lastPreviousTextureId = previousTexture;
        lastPreviousDepthTextureId = previousDepthTexture;
        return new CaptureResult(true, previousValid, sourceColorTexture, sourceDepthTexture,
                previousTexture, previousDepthTexture,
                historyTextures[latestIndex], historyDepthTextures[latestIndex], lastStatus);
    }

    private static int normalizeDepthFormat(int format) {
        // Minecraft 1.21.1 commonly allocates its depth attachment with the
        // unsized GL_DEPTH_COMPONENT internal format. Preserve it: substituting
        // GL_DEPTH_COMPONENT24 can make depth-only framebuffer blits illegal
        // when source and destination depth formats do not match.
        if (format == GL_DEPTH_COMPONENT || format == GL_DEPTH_COMPONENT16 || format == GL_DEPTH_COMPONENT24
                || format == GL_DEPTH_COMPONENT32 || format == GL_DEPTH_COMPONENT32F
                || format == GL_DEPTH24_STENCIL8 || format == GL_DEPTH32F_STENCIL8) return format;
        return 0;
    }

    private static boolean isPackedDepthStencil(int format) {
        return format == GL_DEPTH24_STENCIL8 || format == GL_DEPTH32F_STENCIL8;
    }

    private static int queryTextureInternalFormat(int textureId) {
        int oldActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int[] oldTexture = {0};
        boolean[] textureBindingCaptured = {false};
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            oldTexture[0] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            textureBindingCaptured[0] = true;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
            return GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        } catch (RuntimeException ignored) {
            return 0;
        } finally {
            GlStateRestore restore = new GlStateRestore();
            if (textureBindingCaptured[0]) {
                restore.attempt(() -> GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTexture[0]));
            }
            restore.attempt(() -> GL13.glActiveTexture(oldActiveTexture));
            restore.finish();
        }
    }

    private static boolean isAllocatedFor(int nextWidth, int nextHeight, String nextDimension,
                                          int nextFormat, int nextDepthFormat) {
        return sourceFramebuffer != 0 && width == nextWidth && height == nextHeight
                && dimension.equals(nextDimension) && internalFormat == nextFormat
                && depthInternalFormat == nextDepthFormat
                && historyTextures[0] != 0 && historyTextures[1] != 0
                && historyDepthTextures[0] != 0 && historyDepthTextures[1] != 0;
    }

    private static boolean allocate(int nextWidth, int nextHeight, String nextDimension,
                                    int nextFormat, int nextDepthFormat) {
        int oldReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean restoreReadDefault = isOwnedFramebuffer(oldReadFramebuffer);
        boolean restoreDrawDefault = isOwnedFramebuffer(oldDrawFramebuffer);
        boolean hadAllocation = sourceFramebuffer != 0;
        destroyResources(false);
        allocationLogged = hadAllocation;
        int oldActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int[] oldTexture = {0};
        boolean[] textureBindingCaptured = {false};
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            oldTexture[0] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            textureBindingCaptured[0] = true;
            sourceFramebuffer = GL30.glGenFramebuffers();
            if (sourceFramebuffer == 0) throw new IllegalStateException("Could not allocate source framebuffer");
            for (int i = 0; i < BUFFER_COUNT; i++) {
                historyTextures[i] = GL11.glGenTextures();
                historyDepthTextures[i] = GL11.glGenTextures();
                historyFramebuffers[i] = GL30.glGenFramebuffers();
                if (historyTextures[i] == 0 || historyDepthTextures[i] == 0 || historyFramebuffers[i] == 0) {
                    throw new IllegalStateException("Could not allocate history slot " + i);
                }

                GL11.glBindTexture(GL11.GL_TEXTURE_2D, historyTextures[i]);
                configureHistoryTexture();
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, nextFormat, nextWidth, nextHeight, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);

                GL11.glBindTexture(GL11.GL_TEXTURE_2D, historyDepthTextures[i]);
                configureHistoryTexture();
                if (isPackedDepthStencil(nextDepthFormat)) {
                    int packedType = nextDepthFormat == GL_DEPTH24_STENCIL8
                            ? GL_UNSIGNED_INT_24_8 : GL_FLOAT_32_UNSIGNED_INT_24_8_REV;
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, nextDepthFormat, nextWidth, nextHeight, 0,
                            GL_DEPTH_STENCIL, packedType, (ByteBuffer) null);
                } else {
                    int depthType = (nextDepthFormat == GL_DEPTH_COMPONENT || nextDepthFormat == GL_DEPTH_COMPONENT32F)
                            ? GL11.GL_FLOAT : GL11.GL_UNSIGNED_INT;
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, nextDepthFormat, nextWidth, nextHeight, 0,
                            GL_DEPTH_COMPONENT, depthType, (ByteBuffer) null);
                }

                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, historyFramebuffers[i]);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, historyTextures[i], 0);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                        GL11.GL_TEXTURE_2D, historyDepthTextures[i], 0);
                if (isPackedDepthStencil(nextDepthFormat)) {
                    GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL_STENCIL_ATTACHMENT,
                            GL11.GL_TEXTURE_2D, historyDepthTextures[i], 0);
                }
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
                int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
                if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("History color/depth framebuffer " + i + " incomplete: 0x"
                            + Integer.toHexString(status));
                }
            }
            TemporalGlErrors.check("temporal history texture/FBO allocation");
            width = nextWidth;
            height = nextHeight;
            dimension = nextDimension;
            internalFormat = nextFormat;
            depthInternalFormat = nextDepthFormat;
            latestIndex = -1;
            if (!allocationLogged) {
                RenderCoreLog.info("TemporalFrameHistory allocated | size=" + width + "x" + height
                        + " | color-format=0x" + Integer.toHexString(internalFormat)
                        + " | depth-format=0x" + Integer.toHexString(depthInternalFormat) + " | ping-pong=2");
                allocationLogged = true;
            } else {
                RenderCoreLog.info("TemporalFrameHistory resized/reset | size=" + width + "x" + height
                        + " | color-format=0x" + Integer.toHexString(internalFormat)
                        + " | depth-format=0x" + Integer.toHexString(depthInternalFormat));
            }
            return true;
        } catch (RuntimeException exception) {
            RenderCoreLog.error("Temporal color/depth history allocation failed; capture remains off.", exception);
            destroyResources(false);
            return false;
        } finally {
            GlStateRestore restore = new GlStateRestore();
            if (textureBindingCaptured[0]) {
                restore.attempt(() -> GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTexture[0]));
            }
            restore.attempt(() -> GL13.glActiveTexture(oldActiveTexture));
            restore.attempt(() -> GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,
                    restoreReadDefault ? 0 : oldReadFramebuffer));
            restore.attempt(() -> GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,
                    restoreDrawDefault ? 0 : oldDrawFramebuffer));
            restore.attempt(() -> TemporalGlErrors.logAndClearPending("temporal history allocation state restore"));
            restore.finish();
        }
    }

    private static void configureHistoryTexture() {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    private static void restoreFramebufferState(int oldReadFramebuffer, int oldDrawFramebuffer,
                                                int oldReadBuffer, int oldDrawBuffer) {
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldReadFramebuffer);
        GL11.glReadBuffer(oldReadBuffer);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDrawFramebuffer);
        GL11.glDrawBuffer(oldDrawBuffer);
    }

    private static boolean isOwnedFramebuffer(int framebuffer) {
        if (framebuffer == 0) return false;
        if (framebuffer == sourceFramebuffer) return true;
        for (int id : historyFramebuffers) if (framebuffer == id) return true;
        return false;
    }

    private static void restoreFramebufferBindings(int oldReadFramebuffer, int oldDrawFramebuffer) {
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldReadFramebuffer);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDrawFramebuffer);
    }

    private static CaptureResult failClosedResult(String reason) {
        captureFailedClosed = true;
        captureFailureReason = reason;
        failureCount++;
        lastStatus = reason + " | capture disabled until re-enabled";
        RenderCoreLog.warn("Temporal history capture disabled after structural failure | " + reason);
        return failedResult(lastStatus);
    }

    private static CaptureResult failedResult(String status) {
        lastPreviousFrameValid = false;
        lastPreviousTextureId = 0;
        lastPreviousDepthTextureId = 0;
        return new CaptureResult(false, false, 0, 0, 0, 0, 0, 0, status);
    }

    /** Invalidates history but keeps allocated textures for the next frame. */
    public static void invalidate(String reason) {
        latestIndex = -1;
        lastPreviousFrameValid = false;
        lastPreviousTextureId = 0;
        lastPreviousDepthTextureId = 0;
        lastStatus = reason == null ? "history invalidated" : reason;
    }

    /** Releases all GL resources. Must be called on the render thread with a current context. */
    public static void close() {
        RenderSystem.assertOnRenderThread();
        destroyResources(true);
    }

    private static void destroyResources(boolean log) {
        int oldSourceFramebuffer = sourceFramebuffer;
        sourceFramebuffer = 0;
        int[] oldFramebuffers = historyFramebuffers.clone();
        int[] oldTextures = historyTextures.clone();
        int[] oldDepthTextures = historyDepthTextures.clone();
        java.util.Arrays.fill(historyFramebuffers, 0);
        java.util.Arrays.fill(historyTextures, 0);
        java.util.Arrays.fill(historyDepthTextures, 0);
        width = 0;
        height = 0;
        internalFormat = 0;
        depthInternalFormat = 0;
        latestIndex = -1;
        dimension = "";
        if (log) {
            allocationLogged = false;
            captureFailedClosed = false;
            captureFailureReason = "";
        }
        lastPreviousFrameValid = false;
        lastPreviousTextureId = 0;
        lastPreviousDepthTextureId = 0;
        lastStatus = "disabled / resources released";
        if (log) {
            RenderCoreLog.info("TemporalFrameHistory resources released | captures=" + captureCount + " | failures=" + failureCount);
            captureCount = 0L;
            failureCount = 0L;
        }

        GlResourceCleanup cleanup = new GlResourceCleanup();
        if (oldSourceFramebuffer != 0) cleanup.attempt(() -> GL30.glDeleteFramebuffers(oldSourceFramebuffer));
        for (int i = 0; i < BUFFER_COUNT; i++) {
            final int framebuffer = oldFramebuffers[i];
            final int colorTexture = oldTextures[i];
            final int depthTexture = oldDepthTextures[i];
            if (framebuffer != 0) cleanup.attempt(() -> GL30.glDeleteFramebuffers(framebuffer));
            if (colorTexture != 0) cleanup.attempt(() -> GL11.glDeleteTextures(colorTexture));
            if (depthTexture != 0) cleanup.attempt(() -> GL11.glDeleteTextures(depthTexture));
        }
        cleanup.finish();
    }

    public static boolean snapshotHasPrevious() { return lastPreviousFrameValid; }
    public static int latestTextureId() { return latestIndex >= 0 ? historyTextures[latestIndex] : 0; }
    public static int latestDepthTextureId() { return latestIndex >= 0 ? historyDepthTextures[latestIndex] : 0; }
    public static int previousTextureIdForLatestCapture() { return lastPreviousTextureId; }
    public static int previousDepthTextureIdForLatestCapture() { return lastPreviousDepthTextureId; }

    public static String statusLine() {
        return "frame-history=" + lastStatus + " | previous-valid=" + lastPreviousFrameValid
                + " | previous-color=" + lastPreviousTextureId + " | previous-depth=" + lastPreviousDepthTextureId
                + " | captures=" + captureCount + " | failures=" + failureCount;
    }
}
