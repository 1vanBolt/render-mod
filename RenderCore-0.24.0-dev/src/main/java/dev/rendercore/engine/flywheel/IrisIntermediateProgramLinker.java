package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import net.minecraft.client.renderer.ShaderInstance;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Flywheel ProgramLinker adapter that forwards assembled stage sources to an
 * Iris ShaderInstance factory instead of creating a standalone GL program.
 */
public final class IrisIntermediateProgramLinker extends ProgramLinker {
    private final ShaderInstanceFactory factory;

    public IrisIntermediateProgramLinker(ShaderInstanceFactory factory) {
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    @Override
    public GlProgram link(List<GlShader> shaders, Consumer<GlProgram> preLink) {
        IrisIntermediateGlShader vertex = null;
        IrisIntermediateGlShader fragment = null;
        for (GlShader shader : shaders) {
            if (!(shader instanceof IrisIntermediateGlShader intermediate)) {
                throw new IllegalStateException("Iris linker received a non-intermediate Flywheel shader");
            }
            if (intermediate.type == ShaderType.VERTEX) {
                if (vertex != null) throw new IllegalStateException("Multiple Flywheel vertex stages");
                vertex = intermediate;
            } else if (intermediate.type == ShaderType.FRAGMENT) {
                if (fragment != null) throw new IllegalStateException("Multiple Flywheel fragment stages");
                fragment = intermediate;
            } else {
                throw new IllegalStateException("Unsupported Flywheel shader stage: " + intermediate.type);
            }
        }
        if (vertex == null || fragment == null) {
            throw new IllegalStateException("Iris linker requires exactly one vertex and one fragment stage");
        }

        Optional<ShaderInstance> shader = factory.create(
                new IntermediateProgramSources(vertex.name(), vertex.source(), fragment.name(), fragment.source()));
        ShaderInstance instance = shader.orElseThrow(
                () -> new IllegalStateException("Iris rejected the Flywheel shader program"));
        // Flywheel's preLink callback binds GL attribute/output locations before
        // glLinkProgram(). Iris has already compiled/linked the ShaderInstance,
        // using IrisVertexFormats and its own output directives, so replaying the
        // callback here would be too late and could mutate the wrong GL program.
        return new IrisShaderInstanceGlProgram(instance);
    }

    @FunctionalInterface
    public interface ShaderInstanceFactory {
        Optional<ShaderInstance> create(IntermediateProgramSources sources);
    }

    public record IntermediateProgramSources(
            String vertexName, String vertexSource, String fragmentName, String fragmentSource) {
        public IntermediateProgramSources {
            Objects.requireNonNull(vertexName, "vertexName");
            Objects.requireNonNull(vertexSource, "vertexSource");
            Objects.requireNonNull(fragmentName, "fragmentName");
            Objects.requireNonNull(fragmentSource, "fragmentSource");
        }
    }
}
