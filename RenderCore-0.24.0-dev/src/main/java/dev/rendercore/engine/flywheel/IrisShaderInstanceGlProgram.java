package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.fml.ModList;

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
    private final boolean signedFlywheelUniforms;
    private Material drawMaterial;
    private int meshBaseVertex;
    private int instanceIndex;

    public IrisShaderInstanceGlProgram(ShaderInstance shaderInstance) {
        super(Objects.requireNonNull(shaderInstance, "shaderInstance").getId());
        this.shaderInstance = shaderInstance;
        this.drawUniforms = new IrisFlywheelDrawUniforms(shaderInstance);
        this.signedFlywheelUniforms = ModList.get().isLoaded("sable");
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
        if (isInvalid()) {
            return;
        }
        shaderInstance.apply();
        drawUniforms.apply(drawMaterial, meshBaseVertex, instanceIndex, shadowPass);
    }

    /** True only while this wrapper still references a live Iris-owned program. */
    public boolean isAvailable() {
        return !isInvalid();
    }

    /**
     * Sable exposes Flywheel's lighting scene uniform as a signed integer.
     * Keep this compatibility exception scoped to the exact Flywheel uniform.
     */
    @Override
    public void setUInt(String glslName, int value) {
        if (signedFlywheelUniforms && "_flw_lightingSceneUniform".equals(glslName)) {
            setInt(glslName, value);
            return;
        }
        super.setUInt(glslName, value);
    }

    /** Mirrors Minecraft's ShaderInstance.clear() without transferring ownership. */
    public void clear() {
        if (!isInvalid()) {
            shaderInstance.clear();
        }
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
