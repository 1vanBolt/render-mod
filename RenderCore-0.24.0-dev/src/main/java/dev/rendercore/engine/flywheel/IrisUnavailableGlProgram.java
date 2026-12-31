package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.GlTextureUnit;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import org.joml.Matrix3fc;
import org.joml.Matrix4fc;

/**
 * No-op sentinel returned when Iris rejects a program. Draw managers must skip
 * this exact instance rather than submitting geometry with an unrelated active
 * GL program. It tolerates Flywheel's post-link uniform setup without issuing
 * GL calls against program handle zero.
 */
public final class IrisUnavailableGlProgram extends GlProgram {
    public static final IrisUnavailableGlProgram INSTANCE = new IrisUnavailableGlProgram();

    private IrisUnavailableGlProgram() {
        super(0);
    }

    @Override public void bind() {}
    @Override public void delete() {}
    @Override public int getUniformLocation(String name) { return -1; }
    @Override public void setFloat(String name, float value) {}
    @Override public void setVec2(String name, float x, float y) {}
    @Override public void setVec3(String name, float x, float y, float z) {}
    @Override public void setVec4(String name, float x, float y, float z, float w) {}
    @Override public void setMat4(String name, Matrix4fc matrix) {}
    @Override public void setMat3(String name, Matrix3fc matrix) {}
    @Override public void setBool(String name, boolean value) {}
    @Override public void setUInt(String name, int value) {}
    @Override public void setUVec2(String name, int x, int y) {}
    @Override public void setInt(String name, int value) {}
    @Override public void setUniformBlockBinding(String name, int binding) {}
    @Override public void setSamplerBinding(String name, int binding) {}
    @Override public void setSamplerBinding(String name, GlTextureUnit binding) {}
    @Override public void bindAttribLocation(String name, int binding) {}
    @Override public void bindFragDataLocation(String name, int binding) {}

    @Override
    protected void deleteInternal(int handle) {
        // Sentinel owns no GL object.
    }
}
