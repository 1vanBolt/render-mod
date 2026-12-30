package dev.rendercore.engine.flywheel;

import java.util.Objects;

/**
 * Enforces the ownership and ordering contract for one Iris-backed Flywheel draw.
 *
 * <p>Iris' ShaderInstance is applied before Flywheel environment uniforms and
 * material state. Since material setup can overwrite Iris-owned texture bindings
 * and texture parameters, the extended overload requires a shaderpack-state
 * restoration callback immediately after material setup and before instancing
 * samplers or geometry submission.</p>
 *
 * <p>The callback is supplied by the eventual DrawManager integration; this
 * helper does not perform OpenGL operations itself. The wrapper is always
 * cleared in a finally block, including when setup or drawing fails.</p>
 */
public final class IrisFlywheelDrawSubmission {
    private IrisFlywheelDrawSubmission() {
    }

    /**
     * Compatibility overload for callers that do not mutate Iris-owned texture
     * state. Shaderpack-aware callers must use the overload with an explicit
     * restoration callback; this overload intentionally does not guess GL state.
     */
    public static <M> boolean submit(
            Program<M> program,
            M material,
            int baseVertex,
            int baseInstance,
            boolean shadowPass,
            Runnable environmentSetup,
            Runnable materialSetup,
            Runnable instanceSamplerSetup,
            Runnable draw) {
        return submit(program, material, baseVertex, baseInstance, shadowPass,
                environmentSetup, materialSetup, () -> { }, instanceSamplerSetup, draw);
    }

    /**
     * Submit one draw and restore Iris-owned shaderpack texture state after
     * Flywheel material setup, even if that setup partially mutates state and
     * then throws.
     *
     * @return false when the wrapper is unavailable and the draw was skipped;
     *         true when the draw callback completed.
     */
    public static <M> boolean submit(
            Program<M> program,
            M material,
            int baseVertex,
            int baseInstance,
            boolean shadowPass,
            Runnable environmentSetup,
            Runnable materialSetup,
            Runnable shaderpackStateRestore,
            Runnable instanceSamplerSetup,
            Runnable draw) {
        Objects.requireNonNull(program, "program");
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(environmentSetup, "environmentSetup");
        Objects.requireNonNull(materialSetup, "materialSetup");
        Objects.requireNonNull(shaderpackStateRestore, "shaderpackStateRestore");
        Objects.requireNonNull(instanceSamplerSetup, "instanceSamplerSetup");
        Objects.requireNonNull(draw, "draw");

        if (!program.isAvailable()) {
            return false;
        }

        boolean preparationAttempted = false;
        Throwable primaryFailure = null;
        try {
            preparationAttempted = true;
            program.setAdditionUniform(material, baseVertex, baseInstance, shadowPass);
            program.bind();
            if (!program.isAvailable()) {
                return false;
            }

            environmentSetup.run();
            runAndRestore(materialSetup, shaderpackStateRestore);
            instanceSamplerSetup.run();
            draw.run();
            return true;
        } catch (RuntimeException | Error failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            if (preparationAttempted) {
                try {
                    program.clear();
                } catch (RuntimeException | Error cleanupFailure) {
                    if (primaryFailure != null) {
                        suppress(primaryFailure, cleanupFailure);
                    } else {
                        throw cleanupFailure;
                    }
                }
            }
        }
    }

    private static void suppress(Throwable primaryFailure, Throwable secondaryFailure) {
        if (primaryFailure != secondaryFailure) {
            primaryFailure.addSuppressed(secondaryFailure);
        }
    }

    private static void runAndRestore(Runnable materialSetup, Runnable restore) {
        try {
            materialSetup.run();
        } catch (RuntimeException | Error primaryFailure) {
            try {
                restore.run();
            } catch (RuntimeException | Error restoreFailure) {
                suppress(primaryFailure, restoreFailure);
            }
            throw primaryFailure;
        }
        restore.run();
    }

    /** Minimal Flywheel-facing surface needed for safe submission. */
    public interface Program<M> {
        boolean isAvailable();

        void setAdditionUniform(M material, int baseVertex, int baseInstance, boolean shadowPass);

        void bind();

        void clear();
    }
}
