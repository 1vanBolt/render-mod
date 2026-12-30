package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.Material;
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
    private final IrisFlywheelDrawUniforms drawUniforms;
    private Material drawMaterial;
    private int meshBaseVertex;
    private int instanceIndex;

    public IrisShaderInstanceGlProgram(ShaderInstance shaderInstance) {
        super(Objects.requireNonNull(shaderInstance, "shaderInstance").getId());
        this.shaderInstance = shaderInstance;
        this.drawUniforms = new IrisFlywheelDrawUniforms(shaderInstance);
    }

    /**
     * Stages per-draw state. The values are uploaded after Iris binds the
     * ShaderInstance, immediately before the Flywheel draw submission.
     */
    public void setAdditionUniform(Material material, int baseVertex, int baseInstance) {
        this.drawMaterial = material;
        this.meshBaseVertex = baseVertex;
        this.instanceIndex = baseInstance;
    }

    @Override
    public void bind() {
        bind(false);
    }

    public void bind(boolean shadowPass) {
        shaderInstance.apply();
        drawUniforms.apply(drawMaterial, meshBaseVertex, instanceIndex, shadowPass);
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
