package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.ast.node.Identifier;
import io.github.douira.glsl_transformer.ast.node.TranslationUnit;
import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.node.declaration.DeclarationMember;
import io.github.douira.glsl_transformer.ast.node.declaration.TypeAndInitDeclaration;
import io.github.douira.glsl_transformer.ast.node.expression.LiteralExpression;
import io.github.douira.glsl_transformer.ast.node.external_declaration.DeclarationExternalDeclaration;
import io.github.douira.glsl_transformer.ast.node.type.FullySpecifiedType;
import io.github.douira.glsl_transformer.ast.node.type.qualifier.LayoutQualifier;
import io.github.douira.glsl_transformer.ast.node.type.qualifier.NamedLayoutQualifierPart;
import io.github.douira.glsl_transformer.ast.node.type.qualifier.StorageQualifier;
import io.github.douira.glsl_transformer.ast.node.type.qualifier.TypeQualifier;
import io.github.douira.glsl_transformer.ast.print.ASTPrinter;
import io.github.douira.glsl_transformer.ast.print.PrintType;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.ast.transform.ASTParser;
import io.github.douira.glsl_transformer.util.Type;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Isolated AST prototype for applying captured Flywheel pre-link locations before
 * Iris compiles a shader. Only simple top-level single-variable declarations are
 * supported. The caller must pass the active fragment-output variant, not the
 * union of mutually exclusive OIT outputs.
 */
public final class FlywheelPreLinkBindingApplier {
    private static final Pattern VERSION =
            Pattern.compile("(?m)^[\\t ]*#[\\t ]*version\\s+(\\d+)\\b[^\\r\\n]*");
    private static final Pattern DIRECTIVES =
            Pattern.compile("(?m)^[\\t ]*#[\\t ]*(?:extension|define|undef|pragma)\\b[^\\r\\n]*");
    private static final Pattern ANY_DIRECTIVE =
            Pattern.compile("(?m)^[\\t ]*#[\\t ]*([A-Za-z_][A-Za-z0-9_]*)\\b[^\\r\\n]*");

    private FlywheelPreLinkBindingApplier() {
    }

    public static Result apply(String source, FlywheelPreLinkBindingRecorder.Bindings bindings, Stage stage) {
        if (source == null || source.isBlank()) return Result.reject(Failure.MISSING_SOURCE);
        Objects.requireNonNull(bindings, "bindings");
        Objects.requireNonNull(stage, "stage");

        Matcher versionMatcher = VERSION.matcher(source);
        if (!versionMatcher.find()) return Result.reject(Failure.MISSING_VERSION);
        int version;
        try {
            version = Integer.parseInt(versionMatcher.group(1));
        } catch (NumberFormatException ignored) {
            return Result.reject(Failure.UNSUPPORTED_VERSION);
        }
        if (version < 330) return Result.reject(Failure.UNSUPPORTED_VERSION);
        if (!hasSupportedDirectiveLayout(source, versionMatcher.end())) {
            return Result.reject(Failure.UNSUPPORTED_DIRECTIVE_LAYOUT);
        }

        List<FlywheelPreLinkBindingRecorder.Binding> requested =
                stage == Stage.VERTEX ? bindings.attributes() : bindings.fragmentOutputs();
        if (requested.isEmpty()) return Result.reject(Failure.NO_BINDINGS);

        try {
            ASTParser parser = new ASTParser();
            parser.setThrowParseErrors(true);
            parser.getLexer().version = Version.fromNumber(version);
            TranslationUnit tree = parser.parseTranslationUnit(RootSupplier.DEFAULT, source);

            Set<String> names = new LinkedHashSet<>();
            Set<Integer> locations = new LinkedHashSet<>();
            List<Target> targets = new ArrayList<>();
            for (var binding : requested) {
                if (!names.add(binding.name())) return Result.reject(Failure.DUPLICATE_BINDING_NAME);
                if (!locations.add(binding.location())) return Result.reject(Failure.BINDING_LOCATION_COLLISION);
                Target target = findTarget(tree, binding.name(), stage, binding);
                if (target == null) return Result.reject(Failure.MISSING_OR_AMBIGUOUS_DECLARATION);
                targets.add(target);
            }

            // Do not steal a location already explicitly assigned to an unrelated
            // top-level input/output declaration.
            for (var target : targets) {
                int existing = explicitLocation(target.type());
                if (existing >= 0 && existing != target.binding().location()) {
                    return Result.reject(Failure.EXISTING_LOCATION_CONFLICT);
                }
            }
            for (var declaration : topLevelDeclarations(tree)) {
                if (!(declaration.getDeclaration() instanceof TypeAndInitDeclaration typeAndInit)) continue;
                if (!hasStageStorage(typeAndInit.getType(), stage)) continue;
                int location = explicitLocation(typeAndInit.getType());
                if (location < 0 || !locations.contains(location)) continue;
                // A location qualifier on a multi-declarator declaration applies
                // to the declaration as a whole. Do not skip it during collision
                // checks merely because the declaration has more than one name.
                boolean containsOnlyTargets = typeAndInit.getMembers().stream()
                        .allMatch(member -> names.contains(member.getName().getName()));
                if (!containsOnlyTargets) return Result.reject(Failure.EXISTING_LOCATION_COLLISION);
            }

            for (var target : targets) {
                int current = explicitLocation(target.type());
                if (current == target.binding().location()) continue;
                addLocation(target.type(), target.binding().location(), tree, parser);
            }

            String transformed = ASTPrinter.print(PrintType.SIMPLE, tree);
            transformed = restoreDirectives(source, transformed);
            TranslationUnit verified = parser.parseTranslationUnit(RootSupplier.DEFAULT, transformed);
            for (var binding : requested) {
                Target target = findTarget(verified, binding.name(), stage, binding);
                if (target == null || explicitLocation(target.type()) != binding.location()) {
                    return Result.reject(Failure.ROUND_TRIP_VALIDATION_FAILED);
                }
            }
            return Result.accept(transformed);
        } catch (RuntimeException exception) {
            return Result.reject(Failure.AST_TRANSFORM_FAILED);
        }
    }

    private static List<DeclarationExternalDeclaration> topLevelDeclarations(TranslationUnit tree) {
        return tree.getChildren().stream()
                .filter(DeclarationExternalDeclaration.class::isInstance)
                .map(DeclarationExternalDeclaration.class::cast)
                .toList();
    }

    private static Target findTarget(TranslationUnit tree, String name, Stage stage,
                                     FlywheelPreLinkBindingRecorder.Binding binding) {
        List<Target> matches = new ArrayList<>();
        for (var external : topLevelDeclarations(tree)) {
            if (!(external.getDeclaration() instanceof TypeAndInitDeclaration declaration)) continue;
            for (DeclarationMember member : declaration.getMembers()) {
                if (!member.getName().getName().equals(name)) continue;
                if (declaration.getMembers().size() != 1 || !hasStageStorage(declaration.getType(), stage)) {
                    return null;
                }
                matches.add(new Target(member, declaration.getType(), binding));
            }
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static boolean hasStageStorage(FullySpecifiedType type, Stage stage) {
        if (type.getTypeQualifier() == null) return false;
        StorageQualifier.StorageType expected =
                stage == Stage.VERTEX ? StorageQualifier.StorageType.IN : StorageQualifier.StorageType.OUT;
        return type.getTypeQualifier().getParts().stream()
                .filter(StorageQualifier.class::isInstance)
                .map(StorageQualifier.class::cast)
                .anyMatch(storage -> storage.storageType == expected);
    }

    private static int explicitLocation(FullySpecifiedType type) {
        if (type.getTypeQualifier() == null) return -1;
        List<NamedLayoutQualifierPart> matches = type.getTypeQualifier().getParts().stream()
                .filter(LayoutQualifier.class::isInstance)
                .map(LayoutQualifier.class::cast)
                .flatMap(layout -> layout.getParts().stream())
                .filter(NamedLayoutQualifierPart.class::isInstance)
                .map(NamedLayoutQualifierPart.class::cast)
                .filter(part -> "location".equals(part.getName().getName()))
                .toList();
        if (matches.isEmpty()) return -1;
        if (matches.size() != 1 || !(matches.get(0).getExpression() instanceof LiteralExpression literal)
                || !literal.isInteger()) {
            throw new IllegalArgumentException("non-literal or ambiguous layout(location)");
        }
        long value = literal.getInteger();
        if (value < 0 || value > Integer.MAX_VALUE) throw new IllegalArgumentException("invalid location");
        return (int) value;
    }

    private static void addLocation(FullySpecifiedType type, int location, TranslationUnit tree, ASTParser parser) {
        TranslationUnit qualifierTree = parser.parseTranslationUnit(RootSupplier.DEFAULT,
                "#version 330\nlayout(location = " + location + ") in vec4 _rendercore_location_probe;");
        var qualifierDeclaration = (DeclarationExternalDeclaration) qualifierTree.getChildren().stream()
                .filter(DeclarationExternalDeclaration.class::isInstance).findFirst().orElseThrow();
        var probeType = ((TypeAndInitDeclaration) qualifierDeclaration.getDeclaration()).getType();
        TypeQualifier probeQualifier = probeType.getTypeQualifier();
        if (probeQualifier == null) throw new IllegalStateException("probe layout qualifier missing");

        TypeQualifier existing = type.getTypeQualifier();
        if (existing == null) {
            type.setTypeQualifier(probeQualifier.cloneInto(tree.getRoot()));
            return;
        }

        LayoutQualifier layout = probeQualifier.getParts().stream()
                .filter(LayoutQualifier.class::isInstance).map(LayoutQualifier.class::cast)
                .findFirst().orElseThrow();
        existing.getParts().add(layout.cloneInto(tree.getRoot()));
    }

    /**
     * The AST printer does not retain preprocessor directive positions. This
     * prototype therefore accepts only the small directive set used in a
     * leading preprocessor block. Moving a directive from the middle of a shader
     * to the top can change macro/conditional semantics, so reject that input.
     */
    private static boolean hasSupportedDirectiveLayout(String source, int versionEnd) {
        Matcher matcher = ANY_DIRECTIVE.matcher(source);
        int prefixEnd = versionEnd;
        while (matcher.find()) {
            String name = matcher.group(1);
            if ("version".equals(name)) {
                if (matcher.end() != versionEnd) return false;
                continue;
            }
            if (matcher.start() < versionEnd
                    || !Set.of("extension", "define", "undef", "pragma").contains(name)) return false;
            if (!source.substring(prefixEnd, matcher.start()).isBlank()) return false;
            prefixEnd = matcher.end();
        }
        return true;
    }

    private static String restoreDirectives(String original, String transformed) {
        if (transformed == null || transformed.isBlank()) throw new IllegalStateException("empty AST output");
        List<String> directives = new ArrayList<>();
        Matcher matcher = DIRECTIVES.matcher(original);
        while (matcher.find()) directives.add(matcher.group().strip());
        if (directives.isEmpty()) return transformed;
        Matcher version = VERSION.matcher(transformed);
        if (!version.find()) throw new IllegalStateException("AST printer dropped #version");
        StringBuilder output = new StringBuilder(transformed.length() + directives.size() * 40);
        output.append(transformed, 0, version.end()).append('\n');
        directives.forEach(directive -> output.append(directive).append('\n'));
        output.append(transformed.substring(version.end()).stripLeading());
        return output.toString();
    }

    public enum Stage { VERTEX, FRAGMENT }

    public enum Failure {
        NONE, MISSING_SOURCE, MISSING_VERSION, UNSUPPORTED_VERSION, NO_BINDINGS,
        DUPLICATE_BINDING_NAME, BINDING_LOCATION_COLLISION, MISSING_OR_AMBIGUOUS_DECLARATION,
        EXISTING_LOCATION_CONFLICT, EXISTING_LOCATION_COLLISION, ROUND_TRIP_VALIDATION_FAILED,
        UNSUPPORTED_DIRECTIVE_LAYOUT, AST_TRANSFORM_FAILED
    }

    private record Target(DeclarationMember member, FullySpecifiedType type,
                          FlywheelPreLinkBindingRecorder.Binding binding) {
    }

    public record Result(boolean accepted, Failure failure, String source) {
        public Result {
            Objects.requireNonNull(failure, "failure");
            if (accepted != (failure == Failure.NONE)) throw new IllegalArgumentException("inconsistent result");
            if (accepted && (source == null || source.isBlank())) throw new IllegalArgumentException("missing output");
            if (!accepted && source != null) throw new IllegalArgumentException("rejected result exposes output");
        }
        static Result accept(String source) { return new Result(true, Failure.NONE, source); }
        static Result reject(Failure failure) { return new Result(false, failure, null); }
    }
}
