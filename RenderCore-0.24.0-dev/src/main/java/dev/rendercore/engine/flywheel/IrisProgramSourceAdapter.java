package dev.rendercore.engine.flywheel;

import net.irisshaders.iris.shaderpack.programs.ProgramSource;

import java.util.Optional;

/**
 * Creates an Iris ProgramSource with Flywheel's adapted vertex stage.
 * The original fragment stage and resolved ProgramDirectives are retained exactly.
 */
public final class IrisProgramSourceAdapter {
    private IrisProgramSourceAdapter() {
    }

    public static Optional<ProgramSource> withFlywheelVertexSource(
            IrisProgramSourceResolver.ResolvedProgram resolved,
            String derivedName,
            String vertexSource) {
        if (resolved == null || derivedName == null || derivedName.isBlank()
                || vertexSource == null || vertexSource.isBlank()) {
            return Optional.empty();
        }

        ProgramSource original = resolved.source();
        if (original.getVertexSource().isEmpty() || original.getFragmentSource().isEmpty()) {
            return Optional.empty();
        }

        // Flywheel's Iris bridge does not currently adapt tessellation stages.
        // Reject rather than silently dropping a shaderpack stage or linking an
        // incompatible pipeline.
        if (original.getTessControlSource().isPresent() || original.getTessEvalSource().isPresent()) {
            return Optional.empty();
        }

        ProgramSource derived = new ProgramSource(
                derivedName,
                vertexSource,
                original.getGeometrySource().orElse(null),
                null,
                null,
                original.getFragmentSource().orElseThrow(),
                original.getParent(),
                null,
                null);

        // ProgramSource.withDirectiveOverride uses Iris' existing immutable
        // ProgramDirectives object. This retains DRAWBUFFERS, blend overrides,
        // alpha-test rules, viewport scaling, mipmap and flip directives without
        // depending on private ShaderProperties fields or a constructor mixin.
        return Optional.of(derived.withDirectiveOverride(original.getDirectives()));
    }
}
