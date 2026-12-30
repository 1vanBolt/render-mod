package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.rendercore.logging.RenderCoreLog;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;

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
        IrisIntermediateStagePair stages;
        try {
            stages = IrisIntermediateStagePair.inspect(shaders);
        } catch (IllegalArgumentException invalidStages) {
            RenderCoreLog.warn("Iris intermediate linker rejected Flywheel stage set: "
                    + invalidStages.getMessage());
            return IrisUnavailableGlProgram.INSTANCE;
        }

        Optional<GlProgram> shader;
        try {
            shader = factory.create(new IntermediateProgramSources(
                    stages.vertex().name(), stages.vertex().source(),
                    stages.fragment().name(), stages.fragment().source()));
        } catch (LinkageError | RuntimeException failure) {
            RenderCoreLog.error("Iris intermediate linker rejected Flywheel program", failure);
            return IrisUnavailableGlProgram.INSTANCE;
        }
        if (shader == null || shader.isEmpty()) {
            return IrisUnavailableGlProgram.INSTANCE;
        }
        // Flywheel's preLink callback binds GL attribute/output locations before
        // glLinkProgram(). Iris has already compiled/linked the ShaderInstance,
        // using IrisVertexFormats and its own output directives, so replaying the
        // callback here would be too late and could mutate the wrong GL program.
        return shader.get();
    }

    @FunctionalInterface
    public interface ShaderInstanceFactory {
        Optional<GlProgram> create(IntermediateProgramSources sources);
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
