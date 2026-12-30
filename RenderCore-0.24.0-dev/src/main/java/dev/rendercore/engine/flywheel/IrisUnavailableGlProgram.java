package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.GlTextureUnit;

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

    @Override public void bind() {
    }

    @Override public void delete() {
    }

    @Override public void setUniformBlockBinding(String name, int binding) {
    }

    @Override public void setSamplerBinding(String name, int binding) {
    }

    @Override public void setSamplerBinding(String name, GlTextureUnit binding) {
    }

    @Override
    protected void deleteInternal(int handle) {
        // Sentinel owns no GL object.
    }
}
