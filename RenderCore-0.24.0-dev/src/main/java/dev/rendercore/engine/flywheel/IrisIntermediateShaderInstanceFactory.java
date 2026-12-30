package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.rendercore.logging.RenderCoreLog;
import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.shaderpack.preprocessor.JcppProcessor;

import java.util.ArrayList;
import java.util.Objects;
import net.neoforged.fml.ModList;
import java.util.Optional;

/**
 * Builds an Iris linker factory for one resolved Flywheel program role.
 * Both Iris and Flywheel vertex sources are passed through Iris/JCPP's
 * environment preprocessing before the AST source-composition pipeline.
 */
public final class IrisIntermediateShaderInstanceFactory {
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

        try {
            String irisVertex = resolved.source().getVertexSource().orElseThrow();
            var environmentDefines = new ArrayList<>(StandardMacros.createStandardEnvironmentDefines());
            if (ModList.get().isLoaded("sable")) {
                // IrisFLW's Sable shader variant changes the signedness of selected
                // Flywheel uniforms; the GL upload bridge mirrors that ABI.
                environmentDefines.add(new StringPair("IRISFLW_SABLE_COMPAT", ""));
            }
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
