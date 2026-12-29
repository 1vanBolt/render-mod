package dev.rendercore.temporal;

import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.logging.RenderCoreLog;
import org.lwjgl.opengl.GL11C;

/**
 * Keeps OpenGL errors produced by one temporal stage from being misattributed
 * to a later shader draw. GL errors are sticky until consumed with glGetError.
 */
final class TemporalGlErrors {
    private static final int MAX_ERRORS_PER_DRAIN = 16;

    private TemporalGlErrors() { }

    static String drain() {
        // glGetError consumes the context-wide error queue shared by every mod.
        // Keep this intrusive diagnostic disabled during normal gameplay.
        if (!RenderCoreConfig.get().isVerboseDiagnostics()) return "";
        StringBuilder errors = new StringBuilder();
        for (int i = 0; i < MAX_ERRORS_PER_DRAIN; i++) {
            int error = GL11C.glGetError();
            if (error == GL11C.GL_NO_ERROR) break;
            if (!errors.isEmpty()) errors.append(',');
            errors.append(errorName(error)).append("(0x").append(Integer.toHexString(error)).append(')');
        }
        return errors.toString();
    }

    private static String errorName(int error) {
        return switch (error) {
            case 0x0500 -> "GL_INVALID_ENUM";
            case 0x0501 -> "GL_INVALID_VALUE";
            case 0x0502 -> "GL_INVALID_OPERATION";
            case 0x0503 -> "GL_STACK_OVERFLOW";
            case 0x0504 -> "GL_STACK_UNDERFLOW";
            case 0x0505 -> "GL_OUT_OF_MEMORY";
            case 0x0506 -> "GL_INVALID_FRAMEBUFFER_OPERATION";
            case 0x0507 -> "GL_CONTEXT_LOST";
            default -> "GL_ERROR";
        };
    }

    static void check(String stage) {
        String errors = drain();
        if (!errors.isEmpty()) {
            throw new IllegalStateException(stage + " generated OpenGL error(s): " + errors);
        }
    }

    static void logAndClearPending(String stage) {
        if (!RenderCoreConfig.get().isVerboseDiagnostics()) return;
        String errors = drain();
        if (!errors.isEmpty()) {
            RenderCoreLog.warn("Pre-existing OpenGL error(s) before " + stage + ": " + errors
                    + " | errors cleared to preserve stage attribution.");
        }
    }
}
