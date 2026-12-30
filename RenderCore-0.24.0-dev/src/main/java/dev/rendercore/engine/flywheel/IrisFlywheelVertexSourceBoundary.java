package dev.rendercore.engine.flywheel;

import java.util.List;

/**
 * Enforces the source-stage boundary for the legacy Flywheel vertex rewrite.
 *
 * <p>Input must be JCPP-expanded shaderpack source before Iris' TransformPatcher.
 * Already transformed Iris internals are rejected because the legacy builtin
 * rewrite would no longer see the original identifiers. Color modulation is
 * also rejected until the bridge can preserve Iris' ColorModulator semantics.</p>
 */
public final class IrisFlywheelVertexSourceBoundary {
    private IrisFlywheelVertexSourceBoundary() {
    }

    public enum Failure {
        NONE,
        EMPTY_SOURCE,
        ALREADY_IRIS_TRANSFORMED,
        COLOR_MODULATION_UNSUPPORTED
    }

    public record Result(Failure failure, String identifier) {
        public Result {
            if (failure == null) throw new IllegalArgumentException("failure is required");
            if ((failure == Failure.NONE && identifier != null)
                    || (failure == Failure.ALREADY_IRIS_TRANSFORMED && identifier == null)) {
                throw new IllegalArgumentException("transformed-source rejections require the offending identifier");
            }
        }

        public boolean accepted() {
            return failure == Failure.NONE;
        }
    }

    public static Result inspect(String source) {
        if (source == null || source.isBlank()) {
            return new Result(Failure.EMPTY_SOURCE, null);
        }

        List<GlslSourceTools.Token> tokens = GlslSourceTools.tokenize(source);
        if (tokens.isEmpty()) return new Result(Failure.EMPTY_SOURCE, null);
        for (GlslSourceTools.Token token : tokens) {
            if (token.kind() != GlslSourceTools.TokenKind.IDENTIFIER) continue;
            String name = token.text();
            if (name.startsWith("iris_") || "irisMain".equals(name)
                    || name.startsWith("moj_import")) {
                return new Result(Failure.ALREADY_IRIS_TRANSFORMED, name);
            }
        }

        for (GlslSourceTools.Token token : tokens) {
            if (token.kind() == GlslSourceTools.TokenKind.IDENTIFIER
                    && "gl_Color".equals(token.text())) {
                return new Result(Failure.COLOR_MODULATION_UNSUPPORTED, token.text());
            }
        }

        return new Result(Failure.NONE, null);
    }
}
