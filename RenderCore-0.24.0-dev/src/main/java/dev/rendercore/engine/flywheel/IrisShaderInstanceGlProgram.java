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
 *
 * <p>The draw uniforms are uploaded after Iris applies the ShaderInstance,
 * while the program is current. The caller must set per-draw values before
 * calling {@link #bind()}.</p>
 */
public final class IrisShaderInstanceGlProgram extends GlProgram {
    private final ShaderInstance shaderInstance;
    private final IrisFlywheelDrawUniforms drawUniforms;

    private Material pendingMaterial;
    private int pendingBaseVertex;
    private int pendingBaseInstance;
    private boolean pendingShadowPass;

    public IrisShaderInstanceGlProgram(ShaderInstance shaderInstance) {
        super(Objects.requireNonNull(shaderInstance, "shaderInstance").getId());
        this.shaderInstance = shaderInstance;
        this.drawUniforms = new IrisFlywheelDrawUniforms(shaderInstance.getId());
    }

    /**
     * Supplies per-draw data for the next bind. Shadow state is explicit because
     * Flywheel's PipelineProgramKey does not encode the shadow pass.
     */
    public void setAdditionUniform(Material material, int baseVertex, int baseInstance, boolean shadowPass) {
        this.pendingMaterial = Objects.requireNonNull(material, "material");
        if (baseVertex < 0 || baseInstance < 0) {
            throw new IllegalArgumentException("Flywheel base offsets must be non-negative");
        }
        this.pendingBaseVertex = baseVertex;
        this.pendingBaseInstance = baseInstance;
        this.pendingShadowPass = shadowPass;
    }

    @Override
    public void setUInt(String glslName, int value) {
        if (drawUniforms.usesSignedFlywheelUniforms()
                && "_flw_lightingSceneUniform".equals(glslName)) {
            setInt(glslName, value);
            return;
        }
        super.setUInt(glslName, value);
    }

    @Override
    public void bind() {
        shaderInstance.apply();
        if (pendingMaterial != null) {
            drawUniforms.apply(pendingMaterial, pendingBaseVertex, pendingBaseInstance, pendingShadowPass);
        }
    }

    /** Mirrors Minecraft's ShaderInstance.clear() without transferring ownership. */
    public void clear() {
        shaderInstance.clear();
        pendingMaterial = null;
        pendingBaseVertex = 0;
        pendingBaseInstance = 0;
        pendingShadowPass = false;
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
