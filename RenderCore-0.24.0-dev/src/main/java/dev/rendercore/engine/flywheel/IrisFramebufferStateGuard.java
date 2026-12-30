package dev.rendercore.engine.flywheel;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;

/**
 * Preserves the active framebuffer around Iris ShaderInstance cleanup.
 *
 * <p>Iris 1.8.14 ExtendedShader.clear() clears Iris-owned uniforms/samplers and
 * then binds Minecraft's main render target. Flywheel may be drawing into an
 * Iris G-buffer or shadow framebuffer at that point, so the wrapper must put
 * the previously active framebuffer back before the next draw in the pass.</p>
 *
 * <p>The Iris cleanup path calls bindWrite(false), which does not request a
 * viewport update. This guard therefore restores the framebuffer binding only;
 * it deliberately does not introduce an unnecessary viewport query/update.</p>
 */
public final class IrisFramebufferStateGuard {
    private static final FramebufferAccess OPEN_GL = new FramebufferAccess() {
        @Override
        public int getBoundFramebuffer() {
            return GL11C.glGetInteger(GL30C.GL_FRAMEBUFFER_BINDING);
        }

        @Override
        public void bindFramebuffer(int framebuffer) {
            GlStateManager._glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
        }
    };

    private IrisFramebufferStateGuard() {
    }

    public static void runPreservingFramebuffer(Runnable action) {
        runPreservingFramebuffer(action, OPEN_GL);
    }

    static void runPreservingFramebuffer(Runnable action, FramebufferAccess access) {
        if (action == null) throw new NullPointerException("action");
        if (access == null) throw new NullPointerException("access");

        int previousFramebuffer = access.getBoundFramebuffer();
        Throwable failure = null;
        try {
            action.run();
        } catch (RuntimeException | Error thrown) {
            failure = thrown;
        }

        try {
            access.bindFramebuffer(previousFramebuffer);
        } catch (RuntimeException | Error restoreFailure) {
            if (failure == null) {
                failure = restoreFailure;
            } else if (failure != restoreFailure) {
                failure.addSuppressed(restoreFailure);
            }
        }

        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    interface FramebufferAccess {
        int getBoundFramebuffer();

        void bindFramebuffer(int framebuffer);
    }
}
