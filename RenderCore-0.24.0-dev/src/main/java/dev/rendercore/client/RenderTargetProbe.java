package dev.rendercore.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import dev.rendercore.RenderCore;
import dev.rendercore.logging.RenderCoreLog;
import net.minecraft.client.Minecraft;

/**
 * Safely allocates and binds a scaled off-screen color/depth target once per size change.
 * It deliberately does not redirect world rendering or composite the test target yet.
 */
public final class RenderTargetProbe {
    private TextureTarget target;
    private int lastScale = -1;
    private int lastWidth = -1;
    private int lastHeight = -1;
    private boolean failed;
    private String status = "disabled";
    private boolean wasEnabled;

    public void tick(Minecraft minecraft, boolean enabled, int scalePercent) {
        if (!enabled) {
            if (wasEnabled || target != null) {
                RenderCoreLog.info("Render-target probe disabled by configuration.");
                release();
            }
            wasEnabled = false;
            failed = false;
            status = "disabled";
            return;
        }
        if (!wasEnabled) {
            RenderCoreLog.info("Render-target probe enabled; waiting for a valid main render target.");
        }
        wasEnabled = true;
        if (failed || minecraft == null) return;

        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        if (mainTarget == null || mainTarget.width <= 0 || mainTarget.height <= 0) return;

        int safeScale = Math.max(25, Math.min(100, scalePercent));
        int width = Math.max(1, Math.round(mainTarget.width * safeScale / 100.0f));
        int height = Math.max(1, Math.round(mainTarget.height * safeScale / 100.0f));
        if (target != null && width == lastWidth && height == lastHeight && safeScale == lastScale) return;

        try {
            if (target == null) {
                target = new TextureTarget(width, height, true, true);
            } else {
                target.resize(width, height, true);
            }

            // Validate that the backend can bind the target, then restore the game's main target.
            target.bindWrite(true);
            target.unbindWrite();

            lastScale = safeScale;
            lastWidth = width;
            lastHeight = height;
            status = String.format("ready %dx%d (%d%%)", width, height, safeScale);
            String message = String.format("Render target created and bound successfully | native=%dx%d | off-screen=%dx%d | scale=%d%% | color=true | depth=true",
                    mainTarget.width, mainTarget.height, width, height, safeScale);
            RenderCore.LOGGER.info("Render target probe: native={}x{}, off-screen={}x{}, scale={}%, depth=true",
                    mainTarget.width, mainTarget.height, width, height, safeScale);
            RenderCoreLog.info(message);
        } catch (RuntimeException exception) {
            failed = true;
            status = "failed: " + exception.getClass().getSimpleName();
            RenderCore.LOGGER.error("Render target probe failed; live rendering remains untouched.", exception);
            RenderCoreLog.error("Render-target probe failed. Live rendering was not redirected.", exception);
            release();
        } finally {
            try {
                mainTarget.bindWrite(true);
            } catch (RuntimeException restoreException) {
                RenderCore.LOGGER.error("Could not restore Minecraft's main render target after probe.", restoreException);
                RenderCoreLog.error("Could not restore Minecraft main render target after probe.", restoreException);
            }
        }
    }

    public void release() {
        if (target != null) {
            try {
                target.destroyBuffers();
            } catch (RuntimeException exception) {
                RenderCore.LOGGER.warn("Failed to release RenderCore test target cleanly.", exception);
                RenderCoreLog.error("Failed to release the off-screen test target cleanly.", exception);
            }
        }
        if (target != null) RenderCoreLog.info("Off-screen test target released.");
        target = null;
        lastScale = -1;
        lastWidth = -1;
        lastHeight = -1;
    }

    public String status() {
        return status;
    }

    public boolean isReady() {
        return target != null && !failed;
    }
}
