package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.query.Root;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.ast.query.match.AutoHintedMatcher;
import io.github.douira.glsl_transformer.ast.node.expression.Expression;
import io.github.douira.glsl_transformer.ast.transform.JobParameters;
import io.github.douira.glsl_transformer.ast.transform.SingleASTTransformer;
import io.github.douira.glsl_transformer.parser.ParseShape;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AST-backed rewriting of legacy vertex built-ins used by Flywheel's vertex template.
 *
 * <p>Input must be JCPP-expanded but pre-Iris-TransformPatcher, with legacy
 * built-ins intact. This class only rewrites expressions; it does not inject the Flywheel template,
 * remap extended terrain
 * attributes, propagate tangent/UV mutations, or compile/link a program.</p>
 */
public final class FlywheelVertexBuiltinRewriter {
    private static final Pattern VERSION = Pattern.compile(
            "(?m)^\\s*#version\\s+(\\d+)(?:\\s+\\w+)?[^\\r\\n]*(?:\\r?\\n|$)");
    private static final Pattern EXTENSION_DIRECTIVE = Pattern.compile(
            "(?m)^[\\t ]*#extension\\b[^\\r\\n]*(?:\\\\\\r?\\n[^\\r\\n]*)*(?:\\r?\\n|$)");
    private static final AutoHintedMatcher<Expression> FTRANSFORM =
            new AutoHintedMatcher<>("ftransform()", ParseShape.EXPRESSION);

    private FlywheelVertexBuiltinRewriter() {
    }

    /**
     * Rewrites only AST reference expressions, never comments, string-like tokens,
     * or declarations. An empty map and invalid mappings fail closed.
     */
    public static String rewriteReferences(String source, Map<String, String> replacements) {
        return transform(source, replacements, false);
    }

    /**
     * Applies the contextual Flywheel/Iris legacy input mappings.
     *
     * @param shadowPass whether this program is compiled for the shadow pass
     * @param useLightLut whether the active Iris material path uses the light LUT
     */
    public static String rewriteFlywheelBuiltins(String source,
                                                  boolean shadowPass,
                                                  boolean useLightLut) {
        LinkedHashMap<String, String> replacements = new LinkedHashMap<>();
        replacements.put("gl_Vertex",
                "inverse(gl_ProjectionMatrix * gl_ModelViewMatrix) * flw_viewProjection * flw_vertexPos");
        replacements.put("gl_MultiTexCoord0", "vec4(flw_vertexTexCoord, 0.0, 1.0)");
        replacements.put("gl_Normal", "flw_vertexNormal");
        // Keep gl_Color intact here. Iris' VanillaTransformer must first expand
        // it to iris_Color * iris_ColorModulator; the post-transform adapter then
        // rebinds only iris_Color to flw_vertexColor without losing modulation.
        if (!shadowPass) {
            replacements.put("gl_MultiTexCoord1", "vec4(flw_vertexLight * 256.0, 0.0, 1.0)");
            // Iris aliases gl_MultiTexCoord2 to gl_MultiTexCoord1. Rewrite both
            // before Iris transforms the source so both observe effective Flywheel light.
            replacements.put("gl_MultiTexCoord2", "vec4(flw_vertexLight * 256.0, 0.0, 1.0)");
        }
        String rewritten = transform(source, replacements, true);
        if (useLightLut && !shadowPass) {
            Matcher versionMatcher = VERSION.matcher(rewritten);
            if (!versionMatcher.find()) {
                throw new IllegalArgumentException("GLSL source must contain a #version directive");
            }
            if (rewritten.contains("rendercore_flywheel_light_lut_enabled")) {
                throw new IllegalArgumentException("Flywheel light-LUT marker already exists");
            }
            // Iris has already parsed #extension directives at this stage and
            // rejects unparsed directives such as #define. Keep the marker as a
            // normal GLSL declaration, but place it after every extension directive
            // so it cannot make a later #extension illegal.
            int insertion = versionMatcher.end();
            Matcher extensionMatcher = EXTENSION_DIRECTIVE.matcher(rewritten);
            while (extensionMatcher.find(insertion)) {
                insertion = extensionMatcher.end();
            }
            rewritten = rewritten.substring(0, insertion)
                    + "const int rendercore_flywheel_light_lut_enabled = 1;\n"
                    + rewritten.substring(insertion);
        }
        return rewritten;
    }

    private static String transform(String source,
                                    Map<String, String> replacements,
                                    boolean rewriteFtransform) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(replacements, "replacements");
        if (replacements.isEmpty()) {
            throw new IllegalArgumentException("at least one built-in replacement is required");
        }

        LinkedHashMap<String, String> stableReplacements = new LinkedHashMap<>();
        replacements.forEach((identifier, expression) -> {
            if (identifier == null || !identifier.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                throw new IllegalArgumentException("invalid GLSL identifier: " + identifier);
            }
            if (expression == null || expression.isBlank()) {
                throw new IllegalArgumentException("replacement for " + identifier + " is blank");
            }
            stableReplacements.put(identifier, expression);
        });

        Matcher versionMatcher = VERSION.matcher(source);
        if (!versionMatcher.find()) {
            throw new IllegalArgumentException("GLSL source must contain a #version directive");
        }
        int version = Integer.parseInt(versionMatcher.group(1));

        SingleASTTransformer<JobParameters> transformer = new SingleASTTransformer<>();
        transformer.setRootSupplier(RootSupplier.PREFIX_UNORDERED_ED_EXACT);
        transformer.getLexer().version = Version.fromNumber(version);
        transformer.setTransformation((tree, root) -> root.indexBuildSession(() -> {
            stableReplacements.forEach((identifier, expression) ->
                    root.replaceReferenceExpressions(transformer, identifier, expression));
            if (rewriteFtransform) {
                root.replaceExpressionMatches(transformer, FTRANSFORM,
                        "flw_viewProjection * flw_vertexPos");
            }
        }));

        return transformer.transform(source);
    }

    /** Baseline mappings without light-LUT, shadow, or ftransform context. */
    public static Map<String, String> standardMappings() {
        LinkedHashMap<String, String> mappings = new LinkedHashMap<>();
        mappings.put("gl_Vertex",
                "inverse(gl_ProjectionMatrix * gl_ModelViewMatrix) * flw_viewProjection * flw_vertexPos");
        mappings.put("gl_MultiTexCoord0", "vec4(flw_vertexTexCoord, 0.0, 1.0)");
        mappings.put("gl_Normal", "flw_vertexNormal");
        return java.util.Collections.unmodifiableMap(mappings);
    }

    public static String rewriteStandardBuiltins(String irisVertexSource) {
        return rewriteReferences(irisVertexSource, standardMappings());
    }
}
