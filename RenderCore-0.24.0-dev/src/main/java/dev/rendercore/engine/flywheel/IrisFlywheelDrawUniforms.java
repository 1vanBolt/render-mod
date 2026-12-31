package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.engine.MaterialEncoder;
import net.irisshaders.iris.mixin.texture.TextureAtlasAccessor;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.neoforged.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;
import java.util.Objects;

/**
 * Per-draw uniform bridge for an Iris-owned Flywheel program.
 *
 * <p>This class deliberately does not bind or clear the ShaderInstance and does
 * not submit draws. The caller must call ShaderInstance.apply() first, then
 * invoke {@link #apply(Material, int, int, boolean)} before Flywheel environment
 * and material state setup.</p>
 *
 * <p>Sable's Veil compatibility path requires signed integer uploads for the
 * Flywheel base-vertex and packed-material uniforms. The wrapper also redirects
 * Flywheel's `_flw_lightingSceneUniform` upload when Sable is loaded. The normal
 * Iris path uses unsigned uploads. This switch is scoped to these Flywheel uniforms only.</p>
 */
public final class IrisFlywheelDrawUniforms {
    private static final int DEFAULT_ATLAS_SIZE = 2048;

    private final int projectionLocation;
    private final int modelViewLocation;
    private final int normalLocation;
    private final int atlasSizeLocation;
    private final int baseVertexLocation;
    private final int baseInstanceLocation;
    private final int packedMaterialLocation;
    private final boolean signedFlywheelUniforms;
    private final Matrix4f projectionMatrix = new Matrix4f();
    private final Matrix4f modelViewMatrix = new Matrix4f();
    private final Matrix3f normalMatrix = new Matrix3f();

    public IrisFlywheelDrawUniforms(int programHandle) {
        if (programHandle <= 0) {
            throw new IllegalArgumentException("Iris program handle must be positive");
        }
        projectionLocation = GL20C.glGetUniformLocation(programHandle, "iris_ProjMat");
        modelViewLocation = GL20C.glGetUniformLocation(programHandle, "iris_ModelViewMat");
        normalLocation = GL20C.glGetUniformLocation(programHandle, "iris_NormalMat");
        atlasSizeLocation = GL20C.glGetUniformLocation(programHandle, "atlasSize");
        baseVertexLocation = GL20C.glGetUniformLocation(programHandle, "_flw_baseVertex");
        baseInstanceLocation = GL20C.glGetUniformLocation(programHandle, "_flw_baseInstance");
        packedMaterialLocation = GL20C.glGetUniformLocation(programHandle, "_flw_packedMaterial");
        signedFlywheelUniforms = ModList.get().isLoaded("sable");
    }

    /**
     * Uploads the per-draw Iris matrices and Flywheel material/instance uniforms.
     * Must be called while this program is current, after ShaderInstance.apply().
     */
    public void apply(Material material, int baseVertex, int baseInstance, boolean shadowPass) {
        Objects.requireNonNull(material, "material");
        if (baseVertex < 0 || baseInstance < 0) {
            throw new IllegalArgumentException("Flywheel base offsets must be non-negative");
        }

        if (shadowPass) {
            projectionMatrix.set(ShadowRenderer.PROJECTION);
            modelViewMatrix.set(ShadowRenderer.MODELVIEW);
        } else {
            projectionMatrix.set(CapturedRenderingState.INSTANCE.getGbufferProjection());
            modelViewMatrix.set(CapturedRenderingState.INSTANCE.getGbufferModelView());
        }

        uploadMatrix4(projectionLocation, projectionMatrix);
        uploadMatrix4(modelViewLocation, modelViewMatrix);
        if (normalLocation >= 0) {
            normalMatrix.set(modelViewMatrix).invert().transpose();
            uploadMatrix3(normalLocation, normalMatrix);
        }

        uploadAtlasSize(material);

        if (baseVertexLocation >= 0) {
            if (signedFlywheelUniforms) {
                GL20C.glUniform1i(baseVertexLocation, baseVertex);
            } else {
                GL30C.glUniform1ui(baseVertexLocation, baseVertex);
            }
        }
        if (baseInstanceLocation >= 0) {
            GL20C.glUniform1i(baseInstanceLocation, baseInstance);
        }

        int packedFogAndCutout = MaterialEncoder.packUberShader(material);
        int packedMaterialProperties = MaterialEncoder.packProperties(material);
        if (packedMaterialLocation >= 0) {
            if (signedFlywheelUniforms) {
                GL20C.glUniform2i(packedMaterialLocation, packedFogAndCutout, packedMaterialProperties);
            } else {
                GL30C.glUniform2ui(packedMaterialLocation, packedFogAndCutout, packedMaterialProperties);
            }
        }
    }

    boolean usesSignedFlywheelUniforms() {
        return signedFlywheelUniforms;
    }

    private void uploadAtlasSize(Material material) {
        if (atlasSizeLocation < 0) return;
        var texture = Minecraft.getInstance().getTextureManager().getTexture(material.texture());
        if (texture instanceof TextureAtlas atlas) {
            TextureAtlasAccessor accessor = (TextureAtlasAccessor) (Object) atlas;
            GL20C.glUniform2i(atlasSizeLocation,
                    Math.max(1, accessor.callGetWidth()), Math.max(1, accessor.callGetHeight()));
        } else {
            GL20C.glUniform2i(atlasSizeLocation, DEFAULT_ATLAS_SIZE, DEFAULT_ATLAS_SIZE);
        }
    }

    private static void uploadMatrix4(int location, Matrix4f matrix) {
        if (location < 0) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buffer = stack.mallocFloat(16);
            matrix.get(buffer);
            GL20C.glUniformMatrix4fv(location, false, buffer);
        }
    }

    private static void uploadMatrix3(int location, Matrix3f matrix) {
        if (location < 0) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buffer = stack.mallocFloat(9);
            matrix.get(buffer);
            GL20C.glUniformMatrix3fv(location, false, buffer);
        }
    }
}
