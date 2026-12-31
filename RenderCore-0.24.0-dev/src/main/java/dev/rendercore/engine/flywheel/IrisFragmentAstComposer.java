package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.ast.node.TranslationUnit;
import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.node.external_declaration.FunctionDefinition;
import io.github.douira.glsl_transformer.ast.print.ASTPrinter;
import io.github.douira.glsl_transformer.ast.print.PrintType;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.ast.transform.ASTInjectionPoint;
import io.github.douira.glsl_transformer.ast.transform.ASTParser;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AST-only prototype for inserting a RenderCore-owned helper phase into a
 * preprocessed Iris fragment translation unit.
 *
 * <p>This deliberately does not translate Flywheel material semantics. It proves
 * that a helper declaration and invocation can be inserted structurally while
 * retaining the shaderpack's one main function, output declarations, and
 * preprocessor directives. It is not connected to the live shader factory or
 * fragment capability gate.</p>
 */
public final class IrisFragmentAstComposer {
    static final String HELPER_NAME = "_rendercore_flywheel_fragment_hook";
    private static final Pattern VERSION_DIRECTIVE =
            Pattern.compile("(?m)^[\\t ]*#version\\s+(\\d+)\\b[^\\r\\n]*");
    private static final Pattern PRESERVED_DIRECTIVE =
            Pattern.compile("(?m)^[\\t ]*#(?:extension|define|undef|pragma)\\b[^\\r\\n]*");

    private IrisFragmentAstComposer() {
    }

    public static Result injectProbe(String preprocessedFragmentSource) {
        if (preprocessedFragmentSource == null || preprocessedFragmentSource.isBlank()) {
            return Result.rejected(Failure.MISSING_FRAGMENT_SOURCE);
        }

        try {
            ASTParser parser = new ASTParser();
            parser.setThrowParseErrors(true);
            Matcher versionMatcher = VERSION_DIRECTIVE.matcher(preprocessedFragmentSource);
            if (!versionMatcher.find()) {
                return Result.rejected(Failure.MISSING_VERSION_DIRECTIVE);
            }
            parser.getLexer().version = Version.fromNumber(Integer.parseInt(versionMatcher.group(1)));
            TranslationUnit tree = parser.parseTranslationUnit(RootSupplier.DEFAULT, preprocessedFragmentSource);

            long mainDefinitions = countFunctionDefinitions(tree, "main");
            if (mainDefinitions != 1) {
                return Result.rejected(Failure.EXPECTED_SINGLE_MAIN);
            }

            if (tree.getRoot().identifierIndex.getStream(HELPER_NAME).findAny().isPresent()) {
                return Result.rejected(Failure.HELPER_NAME_COLLISION);
            }

            tree.parseAndInjectNode(parser, ASTInjectionPoint.BEFORE_FUNCTIONS,
                    "void " + HELPER_NAME + "() {}");
            tree.prependMainFunctionBody(parser, HELPER_NAME + "();");

            String transformed = ASTPrinter.print(PrintType.SIMPLE, tree);
            if (transformed == null || transformed.isBlank()) {
                return Result.rejected(Failure.EMPTY_TRANSFORM_OUTPUT);
            }

            // The AST printer intentionally serializes syntax-tree nodes, but
            // preprocessor directives are lexer trivia and are not all retained.
            // Reattach the directives Iris permits through its post-preprocess
            // stage before validating and returning the transformed source.
            transformed = restorePreprocessorDirectives(preprocessedFragmentSource, transformed);

            // Reparse the printed result. This catches malformed AST output before
            // the caller can mistake a successful mutation for valid GLSL.
            TranslationUnit reparsed = parser.parseTranslationUnit(RootSupplier.DEFAULT, transformed);
            long reparsedMainDefinitions = countFunctionDefinitions(reparsed, "main");
            long reparsedHelperDefinitions = countFunctionDefinitions(reparsed, HELPER_NAME);
            if (reparsedMainDefinitions != 1 || reparsedHelperDefinitions != 1) {
                return Result.rejected(Failure.ROUND_TRIP_VALIDATION_FAILED);
            }

            return Result.accepted(transformed);
        } catch (RuntimeException exception) {
            return Result.rejected(Failure.AST_PARSE_OR_TRANSFORM_FAILED);
        }
    }

    private static String restorePreprocessorDirectives(String original, String transformed) {
        LinkedHashSet<String> directives = new LinkedHashSet<>();
        Matcher originalDirectives = PRESERVED_DIRECTIVE.matcher(original);
        while (originalDirectives.find()) {
            directives.add(originalDirectives.group().strip());
        }
        if (directives.isEmpty()) {
            return transformed;
        }

        Matcher outputVersion = VERSION_DIRECTIVE.matcher(transformed);
        if (!outputVersion.find()) {
            throw new IllegalStateException("AST printer dropped the required #version directive");
        }

        StringBuilder restored = new StringBuilder(transformed.length() + directives.size() * 48);
        restored.append(transformed, 0, outputVersion.end()).append('\\n');
        for (String directive : directives) {
            restored.append(directive).append('\\n');
        }
        restored.append(transformed.substring(outputVersion.end()).stripLeading());
        return restored.toString();
    }

    private static long countFunctionDefinitions(TranslationUnit tree, String functionName) {
        return tree.getChildren().stream()
                .filter(FunctionDefinition.class::isInstance)
                .map(FunctionDefinition.class::cast)
                .filter(definition -> functionName.equals(
                        definition.getFunctionPrototype().getName().getName()))
                .count();
    }

    public enum Failure {
        NONE,
        MISSING_FRAGMENT_SOURCE,
        MISSING_VERSION_DIRECTIVE,
        EXPECTED_SINGLE_MAIN,
        HELPER_NAME_COLLISION,
        EMPTY_TRANSFORM_OUTPUT,
        ROUND_TRIP_VALIDATION_FAILED,
        AST_PARSE_OR_TRANSFORM_FAILED
    }

    public record Result(boolean accepted, Failure failure, String source) {
        public Result {
            Objects.requireNonNull(failure, "failure");
            if (accepted != (failure == Failure.NONE)) {
                throw new IllegalArgumentException("accepted state must match AST composer failure");
            }
            if (accepted && (source == null || source.isBlank())) {
                throw new IllegalArgumentException("accepted AST composition requires source");
            }
            if (!accepted && source != null) {
                throw new IllegalArgumentException("rejected AST composition must not expose source");
            }
        }

        static Result accepted(String source) {
            return new Result(true, Failure.NONE, source);
        }

        static Result rejected(Failure failure) {
            return new Result(false, failure, null);
        }
    }
}
