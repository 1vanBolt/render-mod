package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;

import java.util.Objects;

/**
 * Source-carrying Flywheel shader token. It deliberately has no OpenGL shader
 * object: Iris owns preprocessing and compilation of the final ProgramSource.
 */
public final class IrisIntermediateGlShader extends GlShader {
    private final String source;
    private final String name;

    public IrisIntermediateGlShader(String source, ShaderType type, String name) {
        super(0, Objects.requireNonNull(type, "type"), Objects.requireNonNull(name, "name"));
        this.source = Objects.requireNonNull(source, "source");
        this.name = name;
    }

    public String source() {
        return source;
    }

    public String name() {
        return name;
    }

    public boolean invalidated() {
        return isInvalid();
    }

    @Override
    protected void deleteInternal(int handle) {
        // Handle zero is a sentinel only; there is no GL shader to delete.
    }
}
