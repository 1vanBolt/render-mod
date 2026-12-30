package dev.rendercore.engine.flywheel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Rebinds Iris' transformed color attribute to Flywheel's effective vertex color
 * while preserving Iris' ColorModulator and entity-overlay passthrough semantics.
 *
 * <p>This pass must run after Iris' TransformPatcher has completed all AST
 * transformations. It removes only Iris' injected vertex input declaration,
 * then replaces references to that input. The Iris ColorModulator uniform and
 * its alpha-test expressions remain untouched.</p>
 */
public final class IrisFlywheelPostTransformColorAdapter {
    private IrisFlywheelPostTransformColorAdapter() {
    }

    public enum Failure {
        NONE,
        MISSING_FLYWHEEL_VERTEX_COLOR_OUTPUT,
        DUPLICATE_FLYWHEEL_VERTEX_COLOR_OUTPUT,
        DUPLICATE_IRIS_COLOR_INPUT,
        IRIS_COLOR_REFERENCE_WITHOUT_INPUT,
        MISSING_COLOR_MODULATOR,
        MISSING_AO_INPUT
    }

    public record Result(String source, Failure failure, String detail) {
        public Result {
            if (source == null || failure == null) {
                throw new IllegalArgumentException("source and failure are required");
            }
        }

        public boolean accepted() {
            return failure == Failure.NONE;
        }
    }

    public static Result adapt(String transformedVertexSource, boolean useLightLut) {
        if (transformedVertexSource == null || transformedVertexSource.isBlank()) {
            return rejected(transformedVertexSource == null ? "" : transformedVertexSource,
                    Failure.MISSING_FLYWHEEL_VERTEX_COLOR_OUTPUT, "vertex source is empty");
        }

        List<GlslSourceTools.Token> tokens = GlslSourceTools.tokenize(transformedVertexSource);
        List<Declaration> flywheelOutputs = findGlobalDeclarations(tokens, "out", "vec4", "flw_vertexColor");
        if (flywheelOutputs.isEmpty()) {
            return rejected(transformedVertexSource, Failure.MISSING_FLYWHEEL_VERTEX_COLOR_OUTPUT,
                    "expected Flywheel global color output declaration");
        }
        if (flywheelOutputs.size() != 1) {
            return rejected(transformedVertexSource, Failure.DUPLICATE_FLYWHEEL_VERTEX_COLOR_OUTPUT,
                    "expected exactly one Flywheel color output, found " + flywheelOutputs.size());
        }

        List<Declaration> irisInputs = findGlobalDeclarations(tokens, "in", "vec4", "iris_Color");
        if (irisInputs.size() > 1) {
            return rejected(transformedVertexSource, Failure.DUPLICATE_IRIS_COLOR_INPUT,
                    "expected at most one Iris color input, found " + irisInputs.size());
        }
        if (irisInputs.isEmpty()) {
            if (hasIdentifier(tokens, "iris_Color")) {
                return rejected(transformedVertexSource, Failure.IRIS_COLOR_REFERENCE_WITHOUT_INPUT,
                        "Iris color references exist without the expected injected input declaration");
            }
            return accepted(transformedVertexSource);
        }

        String colorExpression = "flw_vertexColor";
        if (useLightLut) {
            if (!hasIdentifier(tokens, "_flw_ao")) {
                return rejected(transformedVertexSource, Failure.MISSING_AO_INPUT,
                        "light-LUT mode requires the _flw_ao input");
            }
            colorExpression = "flw_vertexColor * vec4(_flw_ao, _flw_ao, _flw_ao, 1.0)";
        }
        Declaration input = irisInputs.get(0);
        String withoutIrisInput = transformedVertexSource.substring(0, input.start())
                + transformedVertexSource.substring(input.end());
        String rewritten = GlslSourceTools.replaceIdentifiers(
                withoutIrisInput, Map.of("iris_Color", colorExpression));

        List<GlslSourceTools.Token> rewrittenTokens = GlslSourceTools.tokenize(rewritten);
        if (hasIdentifier(rewrittenTokens, "iris_Color")) {
            return rejected(transformedVertexSource, Failure.IRIS_COLOR_REFERENCE_WITHOUT_INPUT,
                    "not all Iris color references were rebound");
        }
        if (!hasIdentifier(rewrittenTokens, "iris_ColorModulator")) {
            return rejected(transformedVertexSource, Failure.MISSING_COLOR_MODULATOR,
                    "Iris ColorModulator was not preserved after color input rebinding");
        }
        return accepted(rewritten);
    }

    public static boolean hasIdentifier(String source, String identifier) {
        if (source == null) return false;
        return hasIdentifier(GlslSourceTools.tokenize(source), identifier);
    }

    /**
     * Checks the raw pre-transform source for the private marker directive.
     * The GLSL tokenizer intentionally skips preprocessor directives, so this
     * must not be implemented through {@link #hasIdentifier(String, String)}.
     */
    public static boolean hasLightLutMarker(String source) {
        if (source == null) return false;
        return source.lines().anyMatch(line ->
                line.trim().equals("#define rendercore_flywheel_light_lut_enabled 1"));
    }

    public static boolean hasFlywheelVertexAbi(String preTransformVertexSource) {
        if (preTransformVertexSource == null) return false;
        List<GlslSourceTools.Token> tokens = GlslSourceTools.tokenize(preTransformVertexSource);
        return !findGlobalDeclarations(tokens, "out", "vec4", "flw_vertexPos").isEmpty()
                || !findGlobalDeclarations(tokens, "out", "vec4", "flw_vertexColor").isEmpty();
    }

    private static List<Declaration> findGlobalDeclarations(List<GlslSourceTools.Token> tokens,
                                                             String qualifier,
                                                             String type,
                                                             String name) {
        ArrayList<Declaration> found = new ArrayList<>();
        int braceDepth = 0;
        int parenDepth = 0;
        for (int i = 0; i + 3 < tokens.size(); i++) {
            String text = tokens.get(i).text();
            if ("{".equals(text)) {
                braceDepth++;
                continue;
            }
            if ("}".equals(text)) {
                braceDepth--;
                continue;
            }
            if ("(".equals(text)) {
                parenDepth++;
                continue;
            }
            if (")".equals(text)) {
                parenDepth--;
                continue;
            }
            if (braceDepth != 0 || parenDepth != 0) continue;
            if (qualifier.equals(text)
                    && type.equals(tokens.get(i + 1).text())
                    && name.equals(tokens.get(i + 2).text())
                    && ";".equals(tokens.get(i + 3).text())) {
                found.add(new Declaration(tokens.get(i).start(), tokens.get(i + 3).end()));
                i += 3;
            }
        }
        return List.copyOf(found);
    }

    private static boolean hasIdentifier(List<GlslSourceTools.Token> tokens, String name) {
        return tokens.stream().anyMatch(token ->
                token.kind() == GlslSourceTools.TokenKind.IDENTIFIER && name.equals(token.text()));
    }

    private static Result accepted(String source) {
        return new Result(source, Failure.NONE, null);
    }

    private static Result rejected(String source, Failure failure, String detail) {
        return new Result(source, failure, detail);
    }

    private record Declaration(int start, int end) {
    }
}
