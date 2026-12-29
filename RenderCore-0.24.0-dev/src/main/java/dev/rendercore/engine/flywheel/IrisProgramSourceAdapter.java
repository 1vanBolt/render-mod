package dev.rendercore.engine.flywheel;

import net.irisshaders.iris.shaderpack.programs.ProgramSource;

import java.util.Optional;

/**
 * Creates a new Iris ProgramSource around a Flywheel-adapted vertex shader while
 * preserving the original shaderpack program metadata and auxiliary stages.
 */
public final class IrisProgramSourceAdapter {
    private IrisProgramSourceAdapter() {
    }

    public static Optional<ProgramSource> withFlywheelSources(
            IrisProgramSourceResolver.ResolvedProgram resolved,
            String derivedName,
            String vertexSource) {
        if (resolved == null || derivedName == null || derivedName.isBlank()
                || vertexSource == null) {
            return Optional.empty();
        }

        ProgramSource original = resolved.source();
        if (!(original instanceof IrisProgramSourceMetadataAccess metadata)) {
            return Optional.empty();
        }

        if (original.getTessControlSource().isPresent() || original.getTessEvalSource().isPresent()) {
            return Optional.empty();
        }
        String fragmentSource = original.getFragmentSource().orElse(null);
        if (fragmentSource == null) return Optional.empty();

        var properties = metadata.rendercore$getShaderProperties();
        var blendMode = metadata.rendercore$getDefaultBlendModeOverride();
        if (properties == null) return Optional.empty();

        return Optional.of(new ProgramSource(
                derivedName,
                vertexSource,
                original.getGeometrySource().orElse(null),
                original.getTessControlSource().orElse(null),
                original.getTessEvalSource().orElse(null),
                fragmentSource,
                original.getParent(),
                properties,
                blendMode));
    }
}
