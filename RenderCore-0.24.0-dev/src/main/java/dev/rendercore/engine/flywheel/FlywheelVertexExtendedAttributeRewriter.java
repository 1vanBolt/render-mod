package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.node.abstract_node.ASTNode;
import io.github.douira.glsl_transformer.ast.node.declaration.TypeAndInitDeclaration;
import io.github.douira.glsl_transformer.ast.node.expression.ReferenceExpression;
import io.github.douira.glsl_transformer.ast.node.expression.unary.MemberAccessExpression;
import io.github.douira.glsl_transformer.ast.node.external_declaration.DeclarationExternalDeclaration;
import io.github.douira.glsl_transformer.ast.node.type.specifier.BuiltinNumericTypeSpecifier;
import io.github.douira.glsl_transformer.ast.print.ASTPrinter;
import io.github.douira.glsl_transformer.ast.query.Root;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.ast.transform.JobParameters;
import io.github.douira.glsl_transformer.ast.transform.SingleASTTransformer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AST rewrite for Iris extended terrain attributes consumed by Flywheel's
 * extended vertex input template. Inputs must already be Iris/JCPP-preprocessed.
 *
 * <p>This stage removes shaderpack declarations for the four attributes that
 * are supplied by Flywheel's extended vertex stream, then redirects references
 * to the matching Flywheel vertex values.</p>
 */
public final class FlywheelVertexExtendedAttributeRewriter {
    private static final Pattern VERSION = Pattern.compile(
            "(?m)^\\s*#version\\s+(\\d+)(?:\\s+\\w+)?[^\\r\\n]*(?:\\r?\\n|$)");
    private static final Set<String> EXTENDED_ATTRIBUTES = Set.of(
            "at_tangent", "at_midBlock", "mc_Entity", "mc_midTexCoord");

    private FlywheelVertexExtendedAttributeRewriter() {
    }

    /**
     * Removes original extended attribute declarations and redirects their uses.
     * Existing explicit member swizzles are preserved; otherwise the expression
     * is narrowed to the declaration's original vector dimension.
     *
     * @throws IllegalArgumentException for missing version or unsupported dimensions
     * @throws RuntimeException for GLSL parse/AST failures
     */
    public static Result rewrite(String source) {
        Objects.requireNonNull(source, "source");
        Matcher versionMatcher = VERSION.matcher(source);
        if (!versionMatcher.find()) {
            throw new IllegalArgumentException("GLSL source must contain a #version directive");
        }
        int version = Integer.parseInt(versionMatcher.group(1));

        SingleASTTransformer<JobParameters> transformer = new SingleASTTransformer<>();
        transformer.setRootSupplier(RootSupplier.PREFIX_UNORDERED_ED_EXACT);
        transformer.getLexer().version = Version.fromNumber(version);

        Map<String, Integer> dimensions = new LinkedHashMap<>();
        transformer.setTransformation((tree, root) -> root.indexBuildSession(() -> {
            removeOriginalDeclarations(root, dimensions);
            for (String attribute : EXTENDED_ATTRIBUTES) {
                int dimension = dimensions.getOrDefault(attribute,
                        attribute.equals("mc_Entity") ? 2 : 4);
                rewriteReferences(root, transformer, attribute, dimension);
            }
        }));

        String rewritten = transformer.transform(source);
        return new Result(rewritten, Map.copyOf(dimensions));
    }

    private static void removeOriginalDeclarations(Root root, Map<String, Integer> dimensions) {
        root.process(root.nodeIndex.getStream(DeclarationExternalDeclaration.class).distinct(),
                external -> {
                    if (!(external.getDeclaration() instanceof TypeAndInitDeclaration declaration)) {
                        return;
                    }

                    var matchingMembers = declaration.getMembers().stream()
                            .filter(member -> EXTENDED_ATTRIBUTES.contains(member.getName().getName()))
                            .toList();
                    if (matchingMembers.isEmpty()) {
                        return;
                    }
                    if (matchingMembers.size() != declaration.getMembers().size()) {
                        throw new IllegalArgumentException(
                                "extended attributes cannot share a declaration with unrelated variables");
                    }

                    if (!(declaration.getType().getTypeSpecifier()
                            instanceof BuiltinNumericTypeSpecifier numericType)) {
                        throw new IllegalArgumentException("extended vertex attributes must use scalar/vector types");
                    }
                    int[] typeDimensions = numericType.type.getDimensions();
                    if (typeDimensions.length > 1) {
                        throw new IllegalArgumentException("matrix extended vertex attributes are unsupported");
                    }
                    int dimension = typeDimensions.length > 0 ? typeDimensions[0] : 1;
                    for (var member : matchingMembers) {
                        String name = member.getName().getName();
                        if (dimension < 1 || dimension > 4) {
                            throw new IllegalArgumentException(
                                    "unsupported vector dimension for " + name + ": " + dimension);
                        }
                        if (dimensions.putIfAbsent(name, dimension) != null) {
                            throw new IllegalArgumentException("duplicate extended vertex attribute declaration: " + name);
                        }
                    }
                    external.detachAndDelete();
                });
    }

    private static void rewriteReferences(Root root,
                                          SingleASTTransformer<JobParameters> transformer,
                                          String attribute,
                                          int dimension) {
        if (attribute.equals("mc_Entity")) {
            String replacement = mcEntityExpression(dimension);
            root.process(root.identifierIndex.getStream(attribute), identifier -> {
                ASTNode parent = identifier.getParent();
                if (parent instanceof ReferenceExpression reference) {
                    reference.replaceByAndDelete(
                            transformer.parseExpression(identifier.getRoot(), replacement));
                }
            });
            return;
        }

        String replacement = swizzleExpression(attribute, dimension);
        root.process(root.identifierIndex.getStream(attribute), identifier -> {
            ASTNode parent = identifier.getParent();
            if (!(parent instanceof ReferenceExpression reference)) {
                return;
            }

            // Preserve an existing shaderpack swizzle such as at_tangent.xyz.
            String expression = reference.getParent() instanceof MemberAccessExpression
                    ? attribute.equals("at_tangent") ? "_flw_at_tangent"
                    : attribute.equals("at_midBlock") ? "_flw_at_midBlock"
                    : "_flw_mc_midTexCoord"
                    : replacement;
            reference.replaceByAndDelete(
                    transformer.parseExpression(identifier.getRoot(), expression));
        });
    }

    private static String swizzleExpression(String attribute, int dimension) {
        String base = switch (attribute) {
            case "at_tangent" -> "_flw_at_tangent";
            case "at_midBlock" -> "_flw_at_midBlock";
            case "mc_midTexCoord" -> "_flw_mc_midTexCoord";
            default -> throw new IllegalArgumentException("unsupported extended attribute: " + attribute);
        };
        return base + switch (dimension) {
            case 1 -> ".x";
            case 2 -> ".xy";
            case 3 -> ".xyz";
            case 4 -> ".xyzw";
            default -> throw new IllegalArgumentException("unsupported vector dimension: " + dimension);
        };
    }

    private static String mcEntityExpression(int dimension) {
        return switch (dimension) {
            case 1 -> "_flw_v_mc_Entity.x";
            case 2 -> "_flw_v_mc_Entity.xy";
            case 3 -> "vec3(_flw_v_mc_Entity.xy, 0.0)";
            case 4 -> "vec4(_flw_v_mc_Entity.xy, 0.0, 1.0)";
            default -> throw new IllegalArgumentException("unsupported mc_Entity dimension: " + dimension);
        };
    }

    public record Result(String source, Map<String, Integer> originalDimensions) {
        public Result {
            Objects.requireNonNull(source, "source");
            originalDimensions = Map.copyOf(originalDimensions);
        }
    }
}
