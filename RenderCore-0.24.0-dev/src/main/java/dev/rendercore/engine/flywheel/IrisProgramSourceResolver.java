package dev.rendercore.engine.flywheel;

import dev.rendercore.mixin.IrisRenderingPipelineAccessorMixin;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;

import java.util.Optional;

/**
 * Resolves the active shaderpack's world program corresponding to a Flywheel draw role.
 *
 * <p>This only selects the shaderpack source. Vertex-source adaptation, Iris shader
 * construction, and GL program binding are separate stages and are not performed here.</p>
 */
public final class IrisProgramSourceResolver {
    private IrisProgramSourceResolver() {
    }

    public static Optional<ResolvedProgram> resolve(FlywheelProgramRole role, boolean shadowPass) {
        if (role == null) return Optional.empty();

        try {
            if (!IrisApi.getInstance().isShaderPackInUse()) return Optional.empty();
            long pipelineGeneration = FlywheelIrisBridgeLifecycle.snapshot().irisPipelineGeneration();
            WorldRenderingPipeline activePipeline = Iris.getPipelineManager().getPipelineNullable();
            if (!(activePipeline instanceof IrisRenderingPipeline irisPipeline)) {
                return Optional.empty();
            }
            if (FlywheelIrisBridgeLifecycle.snapshot().irisPipelineGeneration() != pipelineGeneration) {
                return Optional.empty();
            }

            ProgramId sourceProgramId = selectSourceProgramId(role, shadowPass);
            ProgramId shaderProgramId = selectShaderProgramId(role, shadowPass);
            ProgramFallbackResolver resolver =
                    ((IrisRenderingPipelineAccessorMixin) irisPipeline).rendercore$getProgramResolver();
            return resolver.resolve(sourceProgramId)
                    .map(source -> new ResolvedProgram(sourceProgramId, shaderProgramId, source,
                            irisPipeline, pipelineGeneration, shadowPass));
        } catch (LinkageError | RuntimeException exception) {
            return Optional.empty();
        }
    }

    static ProgramId selectSourceProgramId(FlywheelProgramRole role, boolean shadowPass) {
        return toProgramId(FlywheelIrisProgramMapping.sourceProgram(role, shadowPass));
    }

    static ProgramId selectShaderProgramId(FlywheelProgramRole role, boolean shadowPass) {
        return toProgramId(FlywheelIrisProgramMapping.shaderProgram(role, shadowPass));
    }

    private static ProgramId toProgramId(FlywheelIrisProgramMapping.Program program) {
        return switch (program) {
            case SHADOW -> ProgramId.Shadow;
            case BLOCK -> ProgramId.Block;
            case TERRAIN -> ProgramId.Terrain;
            case DAMAGED_BLOCK -> ProgramId.DamagedBlock;
        };
    }

    public record ResolvedProgram(ProgramId sourceProgramId, ProgramId programId, ProgramSource source,
                                  IrisRenderingPipeline pipeline, long pipelineGeneration, boolean shadowPass) {
        public ResolvedProgram {
            if (sourceProgramId == null || programId == null || source == null
                    || pipeline == null || pipelineGeneration < 0) {
                throw new IllegalArgumentException("Resolved Iris program requires an ID and source");
            }
        }
    }
}
