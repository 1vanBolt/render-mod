package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.ast.transform.JobParameters;
import io.github.douira.glsl_transformer.ast.transform.SingleASTTransformer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AST-backed rewriting of legacy vertex built-ins used by Flywheel's vertex template.
 *
 * <p>This is deliberately a narrow first stage, not the complete Flywheel/Iris shader
 * merger. Input must already be preprocessed by Iris/JCPP: unresolved conditional
 * and macro directives are outside this parser boundary. It rewrites reference
 * expressions only; it does not inject Flywheel's vertex main body, remap extended
 * terrain attributes, or compile/link a program. Callers must supply replacement
 * expressions from a verified vertex-layout contract.</p>
 *
 * <p>The GLSL AST implementation is provided by Iris at runtime (Iris shades
 * glsl-transformer). Tests use the upstream library as a test dependency.</p>
 */
public final class FlywheelVertexBuiltinRewriter {
    private static final Pattern VERSION = Pattern.compile(
            "(?m)^\\s*#version\\s+(\\d+)(?:\\s+\\w+)?[^\\r\\n]*(?:\\r?\\n|$)");

    private FlywheelVertexBuiltinRewriter() {
    }

    /**
     * Rewrites only AST reference expressions, never comments, string-like tokens,
     * or declarations. The input must be Iris/JCPP-preprocessed. An empty map is
     * rejected to avoid accidentally treating an unconfigured pass as successful.
     *
     * @throws IllegalArgumentException when the source has no usable GLSL version
     *                                  or the replacement map is invalid
     * @throws RuntimeException when GLSL parsing or AST transformation fails
     */
    public static String rewriteReferences(String source, Map<String, String> replacements) {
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
        transformer.setTransformation((tree, root) -> root.indexBuildSession(() ->
                stableReplacements.forEach((identifier, expression) ->
                        root.replaceReferenceExpressions(transformer, identifier, expression))));

        return transformer.transform(source);
    }

    /** Standard legacy vertex inputs mapped to Flywheel's per-instance interface. */
    public static Map<String, String> standardMappings() {
        LinkedHashMap<String, String> mappings = new LinkedHashMap<>();
        mappings.put("gl_Vertex",
                "inverse(gl_ProjectionMatrix * gl_ModelViewMatrix) * flw_viewProjection * flw_vertexPos");
        mappings.put("gl_MultiTexCoord0", "vec4(flw_vertexTexCoord, 0.0, 1.0)");
        mappings.put("gl_Normal", "flw_vertexNormal");
        mappings.put("gl_Color", "flw_vertexColor");
        return java.util.Collections.unmodifiableMap(mappings);
    }

    public static String rewriteStandardBuiltins(String irisVertexSource) {
        return rewriteReferences(irisVertexSource, standardMappings());
    }
}
