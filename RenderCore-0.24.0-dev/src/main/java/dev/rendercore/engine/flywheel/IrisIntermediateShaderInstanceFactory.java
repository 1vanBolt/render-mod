package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.rendercore.logging.RenderCoreLog;
import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.shaderpack.preprocessor.JcppProcessor;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Builds an Iris linker factory for one resolved Flywheel program role.
 * Both Iris and Flywheel vertex sources are passed through Iris/JCPP's
 * environment preprocessing before the AST source-composition pipeline.
 */
public final class IrisIntermediateShaderInstanceFactory {
    private static final AtomicBoolean SABLE_GATE_WARNING_REPORTED = new AtomicBoolean();
    private static final AtomicBoolean FRAGMENT_GATE_WARNING_REPORTED = new AtomicBoolean();

    private IrisIntermediateShaderInstanceFactory() {
    }

    public static IrisIntermediateProgramLinker.ShaderInstanceFactory forResolvedProgram(
            IrisProgramSourceResolver.ResolvedProgram resolved,
            String derivedName,
            FlywheelIrisVertexSourcePipeline.Options options) {
        Objects.requireNonNull(resolved, "resolved");
        if (derivedName == null || derivedName.isBlank()) {
            throw new IllegalArgumentException("derivedName must not be blank");
        }
        Objects.requireNonNull(options, "options");
        if (options.shadowPass() != resolved.shadowPass()) {
            throw new IllegalArgumentException("shadow option does not match resolved Iris program");
        }

        return sources -> create(resolved, derivedName, options, sources);
    }

    private static Optional<GlProgram> create(
            IrisProgramSourceResolver.ResolvedProgram resolved,
            String derivedName,
            FlywheelIrisVertexSourcePipeline.Options options,
            IrisIntermediateProgramLinker.IntermediateProgramSources flywheelSources) {
        if (flywheelSources == null || flywheelSources.vertexSource().isBlank()
                || flywheelSources.fragmentSource().isBlank()) {
            return Optional.empty();
        }

        IrisFlywheelFragmentStageGate.Result fragmentGate =
                IrisFlywheelFragmentStageGate.inspect(flywheelSources.fragmentSource());
        if (!fragmentGate.accepted()) {
            if (FRAGMENT_GATE_WARNING_REPORTED.compareAndSet(false, true)) {
                RenderCoreLog.warn("Iris/Flywheel shader creation is disabled: "
                        + fragmentGate.failure()
                        + "; the Flywheel material/light/fog/cutout fragment pipeline must be "
                        + "composed into Iris' shaderpack fragment before draws can be enabled");
            }
            return Optional.empty();
        }

        // Sable requires a dedicated Flywheel vertex template and additional
        // lighting-scene uniforms. The current RenderCore source pipeline does
        // not implement that ABI, so do not create a partially compatible program.
        if (net.neoforged.fml.ModList.get().isLoaded("sable")) {
            if (SABLE_GATE_WARNING_REPORTED.compareAndSet(false, true)) {
                RenderCoreLog.warn("Iris/Flywheel shader creation is disabled while Sable is loaded; "
                        + "the Sable lighting-scene and shader-template ABI is not implemented yet");
            }
            return Optional.empty();
        }

        try {
            String irisVertex = resolved.source().getVertexSource().orElseThrow();
            Iterable<StringPair> environmentDefines = StandardMacros.createStandardEnvironmentDefines();
            String preprocessedIrisVertex =
                    JcppProcessor.glslPreprocessSource(irisVertex, environmentDefines);
            String preprocessedFlywheelVertex =
                    JcppProcessor.glslPreprocessSource(flywheelSources.vertexSource(), environmentDefines);

            String name = derivedName + "_" + flywheelSources.vertexName()
                    + "_" + flywheelSources.fragmentName();
            return IrisFlywheelShaderFactory.createFromPreprocessedSources(
                    resolved, name, preprocessedIrisVertex, preprocessedFlywheelVertex, options)
                    .map(IrisShaderInstanceGlProgram::new);
        } catch (LinkageError | RuntimeException exception) {
            RenderCoreLog.error("Iris intermediate shader source preprocessing/composition failed", exception);
            return Optional.empty();
        }
    }
}
