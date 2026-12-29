package dev.rendercore.engine.flywheel;

import java.util.Objects;

/**
 * Cheap fail-closed validation for a fully composed Iris/Flywheel vertex shader.
 * This is lexical validation only; the OpenGL driver remains the GLSL semantic validator.
 */
public final class IrisFlywheelVertexSourcePreflight {
    private IrisFlywheelVertexSourcePreflight() {
    }

    public enum Failure {
        NONE,
        EMPTY_SOURCE,
        MISSING_VERSION_DIRECTIVE,
        MISSING_OR_AMBIGUOUS_MAIN,
        MISSING_POSITION_OUTPUT
    }

    public record Result(Failure failure) {
        public boolean accepted() {
            return failure == Failure.NONE;
        }
    }

    public static Result inspect(String source) {
        if (source == null || source.isBlank()) return new Result(Failure.EMPTY_SOURCE);
        if (GlslSourceTools.stripVersionDirective(source).equals(source)) {
            return new Result(Failure.MISSING_VERSION_DIRECTIVE);
        }
        if (GlslSourceTools.findMainFunction(source).isEmpty()) {
            return new Result(Failure.MISSING_OR_AMBIGUOUS_MAIN);
        }
        boolean writesPosition = GlslSourceTools.tokenize(source).stream()
                .anyMatch(token -> token.kind() == GlslSourceTools.TokenKind.IDENTIFIER
                        && "gl_Position".equals(token.text()));
        if (!writesPosition) return new Result(Failure.MISSING_POSITION_OUTPUT);
        return new Result(Failure.NONE);
    }
}
