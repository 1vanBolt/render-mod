package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;

import java.util.List;

/** Pure validation of the exact vertex/fragment source-token pair expected by Iris. */
public record IrisIntermediateStagePair(
        IrisIntermediateGlShader vertex, IrisIntermediateGlShader fragment) {

    public IrisIntermediateStagePair {
        if (vertex == null || fragment == null) {
            throw new IllegalArgumentException("Iris program requires vertex and fragment source tokens");
        }
    }

    public static IrisIntermediateStagePair inspect(List<GlShader> shaders) {
        if (shaders == null) throw new IllegalArgumentException("shader stages must not be null");
        IrisIntermediateGlShader vertex = null;
        IrisIntermediateGlShader fragment = null;
        for (GlShader shader : shaders) {
            if (!(shader instanceof IrisIntermediateGlShader intermediate)) {
                throw new IllegalArgumentException("Iris linker received a non-intermediate Flywheel shader");
            }
            if (intermediate.type == ShaderType.VERTEX) {
                if (vertex != null) throw new IllegalArgumentException("Multiple Flywheel vertex stages");
                vertex = intermediate;
            } else if (intermediate.type == ShaderType.FRAGMENT) {
                if (fragment != null) throw new IllegalArgumentException("Multiple Flywheel fragment stages");
                fragment = intermediate;
            } else {
                throw new IllegalArgumentException("Unsupported Flywheel shader stage: " + intermediate.type);
            }
        }
        if (vertex == null || fragment == null) {
            throw new IllegalArgumentException("Iris linker requires exactly one vertex and one fragment stage");
        }
        return new IrisIntermediateStagePair(vertex, fragment);
    }
}
