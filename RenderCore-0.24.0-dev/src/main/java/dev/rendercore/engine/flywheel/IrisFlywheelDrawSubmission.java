package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.Material;

import java.util.Objects;

/**
 * Enforces the ownership and ordering contract for one Iris-backed Flywheel draw.
 *
 * <p>Iris' ShaderInstance must be applied before Flywheel environment uniforms,
 * material state, instance sampler and geometry submission are performed. The
 * wrapper is always cleared in a finally block so no per-draw state leaks into
 * the next draw, including when a callback throws.</p>
 *
 * <p>This helper does not bind textures, change GL state, or submit geometry by
 * itself. The DrawManager supplies those operations in the correct order.</p>
 */
public final class IrisFlywheelDrawSubmission {
    private IrisFlywheelDrawSubmission() {
    }

    /**
     * Submit one draw through an Iris-owned program.
     *
     * @return false when the wrapper is unavailable and the draw was skipped;
     *         true when the draw callback completed.
     */
    public static boolean submit(
            Program program,
            Material material,
            int baseVertex,
            int baseInstance,
            boolean shadowPass,
            Runnable environmentSetup,
            Runnable materialSetup,
            Runnable instanceSamplerSetup,
            Runnable draw) {
        Objects.requireNonNull(program, "program");
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(environmentSetup, "environmentSetup");
        Objects.requireNonNull(materialSetup, "materialSetup");
        Objects.requireNonNull(instanceSamplerSetup, "instanceSamplerSetup");
        Objects.requireNonNull(draw, "draw");

        if (!program.isAvailable()) {
            return false;
        }

        boolean preparationAttempted = false;
        try {
            preparationAttempted = true;
            program.setAdditionUniform(material, baseVertex, baseInstance, shadowPass);
            program.bind();
            if (!program.isAvailable()) {
                return false;
            }

            environmentSetup.run();
            materialSetup.run();
            instanceSamplerSetup.run();
            draw.run();
            return true;
        } finally {
            if (preparationAttempted) {
                program.clear();
            }
        }
    }

    /** Minimal Flywheel-facing surface needed for safe submission. */
    public interface Program {
        boolean isAvailable();

        void setAdditionUniform(Material material, int baseVertex, int baseInstance, boolean shadowPass);

        void bind();

        void clear();
    }
}
