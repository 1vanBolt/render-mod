package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.engine.MaterialEncoder;
import net.irisshaders.iris.mixin.texture.TextureAtlasAccessor;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import com.mojang.blaze3d.shaders.Uniform;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.neoforged.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;
import java.util.Objects;

import static org.lwjgl.opengl.GL20.glGetUniformLocation;
import static org.lwjgl.opengl.GL20.glUniform1i;
import static org.lwjgl.opengl.GL20.glUniform2i;
import static org.lwjgl.opengl.GL20.glUniformMatrix3fv;
import static org.lwjgl.opengl.GL20.glUniformMatrix4fv;
import static org.lwjgl.opengl.GL30.glUniform1ui;
import static org.lwjgl.opengl.GL30.glUniform2ui;

/**
 * Uploads the per-draw state expected by Flywheel's instancing vertex pipeline
 * into an Iris-owned ShaderInstance. Call {@link #apply} only after the
 * ShaderInstance has been applied/bound.
 *
 * <p>Sable's shader path expects the Flywheel packed uniforms as signed ints;
 * the regular Iris path uses unsigned uniforms. Keep this decision local to
 * these Flywheel-specific uniforms rather than changing generic GlProgram
 * uniform behavior.</p>
 */
public final class IrisFlywheelDrawUniforms {
    private final int projection;
    private final int modelView;
    private final int normal;
    private final int atlasSize;
    private final int baseVertex;
    private final int baseInstance;
    private final int packedMaterial;
    private final boolean signedFlywheelUniforms;

    public IrisFlywheelDrawUniforms(ShaderInstance shaderInstance) {
        Objects.requireNonNull(shaderInstance, "shaderInstance");
        // IrisFLW needs this guard because ShaderInstance.apply() can dereference
        // MODEL_VIEW_MATRIX even when the shaderpack optimized the uniform away.
        if (shaderInstance.MODEL_VIEW_MATRIX == null) {
            shaderInstance.MODEL_VIEW_MATRIX = new Uniform("ModelViewMat", 10, 16, shaderInstance);
            shaderInstance.MODEL_VIEW_MATRIX.set(new Matrix4f());
        }
        int program = shaderInstance.getId();
        projection = glGetUniformLocation(program, "iris_ProjMat");
        modelView = glGetUniformLocation(program, "iris_ModelViewMat");
        normal = glGetUniformLocation(program, "iris_NormalMat");
        atlasSize = glGetUniformLocation(program, "atlasSize");
        baseVertex = glGetUniformLocation(program, "_flw_baseVertex");
        baseInstance = glGetUniformLocation(program, "_flw_baseInstance");
        packedMaterial = glGetUniformLocation(program, "_flw_packedMaterial");
        signedFlywheelUniforms = ModList.get().isLoaded("sable");
    }

    public void apply(Material material, int meshBaseVertex, int instanceIndex, boolean shadowPass) {
        Matrix4f projectionMatrix;
        Matrix4f modelViewMatrix;
        if (shadowPass) {
            projectionMatrix = ShadowRenderer.PROJECTION;
            modelViewMatrix = ShadowRenderer.MODELVIEW;
        } else {
            projectionMatrix = (Matrix4f) CapturedRenderingState.INSTANCE.getGbufferProjection();
            modelViewMatrix = (Matrix4f) CapturedRenderingState.INSTANCE.getGbufferModelView();
        }

        uploadMatrix4(projection, projectionMatrix);
        uploadMatrix4(modelView, modelViewMatrix);
        uploadNormal(modelViewMatrix);

        if (baseVertex >= 0) {
            if (signedFlywheelUniforms) glUniform1i(baseVertex, meshBaseVertex);
            else glUniform1ui(baseVertex, meshBaseVertex);
        }
        if (baseInstance >= 0) glUniform1i(baseInstance, instanceIndex);

        if (material == null) {
            uploadAtlasSize(2048, 2048);
            return;
        }

        var texture = Minecraft.getInstance().getTextureManager().getTexture(material.texture());
        if (texture instanceof TextureAtlas atlas) {
            TextureAtlasAccessor accessor = (TextureAtlasAccessor) atlas;
            uploadAtlasSize(accessor.callGetWidth(), accessor.callGetHeight());
        } else {
            uploadAtlasSize(2048, 2048);
        }

        int packedFogAndCutout = MaterialEncoder.packUberShader(material);
        int packedProperties = MaterialEncoder.packProperties(material);
        if (packedMaterial >= 0) {
            if (signedFlywheelUniforms) glUniform2i(packedMaterial, packedFogAndCutout, packedProperties);
            else glUniform2ui(packedMaterial, packedFogAndCutout, packedProperties);
        }
    }

    private void uploadAtlasSize(int width, int height) {
        if (atlasSize >= 0) glUniform2i(atlasSize, width, height);
    }

    private void uploadMatrix4(int location, Matrix4f matrix) {
        if (location < 0 || matrix == null) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buffer = matrix.get(stack.mallocFloat(16));
            glUniformMatrix4fv(location, false, buffer);
        }
    }

    private void uploadNormal(Matrix4f modelViewMatrix) {
        if (normal < 0 || modelViewMatrix == null) return;
        Matrix3f normalMatrix = new Matrix3f(modelViewMatrix).invert().transpose();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buffer = normalMatrix.get(stack.mallocFloat(9));
            glUniformMatrix3fv(normal, false, buffer);
        }
    }
}
