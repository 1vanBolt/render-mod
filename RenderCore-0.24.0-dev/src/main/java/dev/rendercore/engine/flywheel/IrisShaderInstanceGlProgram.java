package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import net.minecraft.client.renderer.ShaderInstance;

import java.util.Objects;

/**
 * Flywheel-facing GlProgram handle backed by an Iris-owned ShaderInstance.
 *
 * <p>Iris remains the sole owner of the underlying GL program. This wrapper
 * delegates bind/clear to ShaderInstance and invalidates only its local handle
 * when Flywheel drops the wrapper. It never calls ShaderInstance.close() or
 * glDeleteProgram().</p>
 */
public final class IrisShaderInstanceGlProgram extends GlProgram {
    private final ShaderInstance shaderInstance;

    public IrisShaderInstanceGlProgram(ShaderInstance shaderInstance) {
        super(Objects.requireNonNull(shaderInstance, "shaderInstance").getId());
        this.shaderInstance = shaderInstance;
    }

    @Override
    public void bind() {
        shaderInstance.apply();
    }

    /** Mirrors Minecraft's ShaderInstance.clear() without transferring ownership. */
    public void clear() {
        shaderInstance.clear();
    }

    public ShaderInstance shaderInstance() {
        return shaderInstance;
    }

    /**
     * Flywheel owns this wrapper, not Iris' GL program. Mark the wrapper handle
     * invalid so stale Flywheel cache entries cannot keep using it; leave actual
     * GL deletion to IrisRenderingPipeline when it destroys the ShaderInstance.
     */
    @Override
    public void delete() {
        if (!isInvalid()) {
            invalidateHandle();
        }
    }

    @Override
    protected void deleteInternal(int handle) {
        // Intentionally empty. The ShaderInstance and its GL program are Iris-owned.
    }
}
