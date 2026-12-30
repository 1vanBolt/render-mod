package dev.rendercore.engine.flywheel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Conservative source-level validator for the final Iris vertex/fragment varying interface.
 *
 * <p>This intentionally supports only simple global scalar/vector/matrix declarations.
 * Interface blocks, struct varyings, unsized arrays, comma declarations, and unknown
 * qualifiers fail closed. The OpenGL driver link remains authoritative.</p>
 */
public final class IrisFlywheelStageInterfaceValidator {
    private IrisFlywheelStageInterfaceValidator() {
    }

    public enum Failure {
        NONE,
        EMPTY_VERTEX_SOURCE,
        EMPTY_FRAGMENT_SOURCE,
        MALFORMED_DECLARATION,
        UNSUPPORTED_DECLARATION,
        DUPLICATE_VARYING,
        MISSING_VERTEX_OUTPUT,
        TYPE_MISMATCH,
        ARRAY_MISMATCH,
        INTERPOLATION_MISMATCH,
        LOCATION_MISMATCH,
        LOCATION_OVERLAP,
        DUPLICATE_LAYOUT_QUALIFIER,
        DUPLICATE_INTERPOLATION_QUALIFIER,
        INTEGER_VARYING_REQUIRES_FLAT
    }

    public record Varying(String name, String type, String interpolation,
                          int arrayLength, Integer location, int component) {
    }

    public record Result(Failure failure, String varying, String detail) {
        public Result {
            if (failure == null) throw new IllegalArgumentException("failure is required");
            if (failure == Failure.NONE && (varying != null || detail != null)) {
                throw new IllegalArgumentException("successful result cannot carry a failure detail");
            }
        }

        public boolean accepted() {
            return failure == Failure.NONE;
        }
    }

    public static Result inspect(String vertexSource, String fragmentSource) {
        if (vertexSource == null || vertexSource.isBlank()) {
            return fail(Failure.EMPTY_VERTEX_SOURCE, null, "vertex source is empty");
        }
        if (fragmentSource == null || fragmentSource.isBlank()) {
            return fail(Failure.EMPTY_FRAGMENT_SOURCE, null, "fragment source is empty");
        }

        ParseResult vertex = parse(vertexSource, "out");
        if (vertex.failure != null) return vertex.failure;
        ParseResult fragment = parse(fragmentSource, "in");
        if (fragment.failure != null) return fragment.failure;

        Map<String, Varying> vertexByName = new HashMap<>();
        Map<String, Varying> vertexByLocation = new HashMap<>();
        Map<String, Varying> fragmentNames = new HashMap<>();
        Map<String, Varying> fragmentLocations = new HashMap<>();
        for (Varying output : vertex.varyings) {
            if (output.name().startsWith("gl_")) continue;
            if (vertexByName.putIfAbsent(output.name(), output) != null) {
                return fail(Failure.DUPLICATE_VARYING, output.name(), "duplicate vertex output");
            }
            if (output.location() != null) {
                for (int component = output.component();
                     component < output.component() + locationComponentCount(output.type()); component++) {
                    String key = output.location() + ":" + component;
                    if (vertexByLocation.putIfAbsent(key, output) != null) {
                        return fail(Failure.LOCATION_OVERLAP, output.name(),
                                "vertex output overlaps an existing explicit location component " + key);
                    }
                }
            }
        }

        for (Varying input : fragment.varyings) {
            if (input.name().startsWith("gl_")) continue;
            if (fragmentNames.putIfAbsent(input.name(), input) != null) {
                return fail(Failure.DUPLICATE_VARYING, input.name(), "duplicate fragment input");
            }
            if (input.location() != null) {
                for (int component = input.component();
                     component < input.component() + locationComponentCount(input.type()); component++) {
                    String occupied = input.location() + ":" + component;
                    if (fragmentLocations.putIfAbsent(occupied, input) != null) {
                        return fail(Failure.LOCATION_OVERLAP, input.name(),
                                "fragment input overlaps an existing explicit location component " + occupied);
                    }
                }
            }
            Varying output = vertexByName.get(input.name());
            if (input.location() != null) {
                String key = input.location() + ":" + input.component();
                Varying byLocation = vertexByLocation.get(key);
                if (output == null) output = byLocation;
                else if (byLocation != output) {
                    return fail(Failure.LOCATION_MISMATCH, input.name(),
                            "name and explicit location resolve to different vertex outputs");
                }
            }
            if (output == null) {
                return fail(Failure.MISSING_VERTEX_OUTPUT, input.name(),
                        "fragment input has no matching vertex output");
            }
            if (!output.type().equals(input.type())) {
                return fail(Failure.TYPE_MISMATCH, input.name(),
                        "vertex type " + output.type() + " != fragment type " + input.type());
            }
            if (output.arrayLength() != input.arrayLength()) {
                return fail(Failure.ARRAY_MISMATCH, input.name(),
                        "vertex array length " + output.arrayLength()
                                + " != fragment array length " + input.arrayLength());
            }
            if (!output.interpolation().equals(input.interpolation())) {
                return fail(Failure.INTERPOLATION_MISMATCH, input.name(),
                        "vertex interpolation " + output.interpolation()
                                + " != fragment interpolation " + input.interpolation());
            }
            if (isIntegerVarying(input.type()) && !"flat".equals(input.interpolation())) {
                return fail(Failure.INTEGER_VARYING_REQUIRES_FLAT, input.name(),
                        "integer/bool varyings require flat interpolation");
            }
            if (!sameLocation(output, input)) {
                return fail(Failure.LOCATION_MISMATCH, input.name(),
                        "explicit location/component must match on both stages");
            }
        }
        return new Result(Failure.NONE, null, null);
    }

    private static boolean sameLocation(Varying output, Varying input) {
        return java.util.Objects.equals(output.location(), input.location())
                && output.component() == input.component();
    }

    private static int locationComponentCount(String type) {
        return switch (type) {
            case "float", "int", "uint", "bool" -> 1;
            case "vec2", "ivec2", "uvec2", "bvec2" -> 2;
            case "vec3", "ivec3", "uvec3", "bvec3" -> 3;
            case "vec4", "ivec4", "uvec4", "bvec4" -> 4;
            default -> 0;
        };
    }

    private static boolean isIntegerVarying(String type) {
        return type.equals("int") || type.equals("uint") || type.equals("bool")
                || type.startsWith("ivec") || type.startsWith("uvec") || type.startsWith("bvec");
    }

    private static ParseResult parse(String source, String direction) {
        List<GlslSourceTools.Token> tokens = GlslSourceTools.tokenize(source);
        ArrayList<Varying> varyings = new ArrayList<>();
        int braceDepth = 0;
        int parenDepth = 0;
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i).text();
            if ("{".equals(token)) {
                braceDepth++;
                continue;
            }
            if ("}".equals(token)) {
                braceDepth--;
                if (braceDepth < 0) return ParseResult.failed(Failure.MALFORMED_DECLARATION,
                        null, "unbalanced closing brace");
                continue;
            }
            if ("(".equals(token)) {
                parenDepth++;
                continue;
            }
            if (")".equals(token)) {
                parenDepth--;
                if (parenDepth < 0) return ParseResult.failed(Failure.MALFORMED_DECLARATION,
                        null, "unbalanced closing parenthesis");
                continue;
            }
            if (braceDepth != 0 || parenDepth != 0 || !direction.equals(token)) continue;

            int statementStart = i - 1;
            while (statementStart >= 0) {
                String previous = tokens.get(statementStart).text();
                if (";".equals(previous) || "{".equals(previous) || "}".equals(previous)) break;
                statementStart--;
            }
            statementStart++;
            Declaration declaration = parseDeclaration(tokens, statementStart, i);
            if (declaration.failure != null) {
                return ParseResult.failed(declaration.failure, declaration.name, declaration.detail);
            }
            varyings.add(declaration.varying);
        }
        if (braceDepth != 0 || parenDepth != 0) {
            return ParseResult.failed(Failure.MALFORMED_DECLARATION, null,
                    "unbalanced braces or parentheses");
        }
        return ParseResult.success(varyings);
    }

    private static Declaration parseDeclaration(List<GlslSourceTools.Token> tokens,
                                                 int start, int directionIndex) {
        String interpolation = "smooth";
        boolean interpolationSpecified = false;
        Integer location = null;
        int component = 0;
        boolean componentSpecified = false;
        int i = start;
        while (i < directionIndex) {
            String value = tokens.get(i).text();
            if ("layout".equals(value)) {
                if (i + 1 >= directionIndex || !"(".equals(tokens.get(i + 1).text())) {
                    return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                            "malformed layout qualifier");
                }
                int close = find(tokens, i + 1, directionIndex, ")");
                if (close < 0) return Declaration.failed(Failure.UNSUPPORTED_DECLARATION,
                        null, "unterminated layout qualifier");
                if (close == i + 2) {
                    return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                            "empty layout qualifier");
                }
                for (int p = i + 2; p < close;) {
                    String key = tokens.get(p).text();
                    if (p + 2 >= close || !"=".equals(tokens.get(p + 1).text())) {
                        return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                                "only location/component layout keys are supported");
                    }
                    Integer number = integer(tokens.get(p + 2).text());
                    if (number == null) return Declaration.failed(Failure.UNSUPPORTED_DECLARATION,
                            null, "layout value must be an integer literal");
                    if (number < 0) return Declaration.failed(Failure.UNSUPPORTED_DECLARATION,
                            null, "layout location/component values must be non-negative");
                    if ("location".equals(key)) {
                        if (location != null) {
                            return Declaration.failed(Failure.DUPLICATE_LAYOUT_QUALIFIER, null,
                                    "duplicate location layout qualifier");
                        }
                        location = number;
                    } else if ("component".equals(key)) {
                        if (componentSpecified) {
                            return Declaration.failed(Failure.DUPLICATE_LAYOUT_QUALIFIER, null,
                                    "duplicate component layout qualifier");
                        }
                        component = number;
                        componentSpecified = true;
                    } else return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                                "unsupported layout key " + key);
                    p += 3;
                    if (p < close) {
                        if (!",".equals(tokens.get(p).text())) {
                            return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                                    "malformed layout qualifier separator");
                        }
                        p++;
                        if (p >= close) {
                            return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                                    "layout qualifier must not end with a comma");
                        }
                    }
                }
                i = close + 1;
            } else if ("flat".equals(value) || "smooth".equals(value) || "noperspective".equals(value)) {
                if (interpolationSpecified) {
                    return Declaration.failed(Failure.DUPLICATE_INTERPOLATION_QUALIFIER, null,
                            "multiple interpolation qualifiers are not supported");
                }
                interpolation = value;
                interpolationSpecified = true;
                i++;
            } else if ("centroid".equals(value) || "sample".equals(value)
                    || "invariant".equals(value) || "precise".equals(value)) {
                return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                        "unsupported interpolation/qualifier " + value);
            } else if ("highp".equals(value) || "mediump".equals(value) || "lowp".equals(value)) {
                i++;
            } else {
                return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, null,
                        "unsupported varying qualifier " + value);
            }
        }

        int cursor = directionIndex + 1;
        while (cursor < tokens.size() && isPrecision(tokens.get(cursor).text())) cursor++;
        if (cursor + 1 >= tokens.size()) {
            return Declaration.failed(Failure.MALFORMED_DECLARATION, null,
                    "missing varying type or name");
        }
        String type = tokens.get(cursor++).text();
        String name = tokens.get(cursor++).text();
        if ("{".equals(name)) {
            return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, type,
                    "interface blocks are not supported");
        }
        if (!isIdentifier(type) || !isIdentifier(name)) {
            return Declaration.failed(Failure.MALFORMED_DECLARATION, name,
                    "varying type/name must be identifiers");
        }
        if (!isSupportedType(type)) {
            return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                    "unsupported varying type " + type);
        }
        if (location == null && componentSpecified) {
            return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                    "component requires an explicit location");
        }
        int arrayLength = 0;
        if (cursor < tokens.size() && "[".equals(tokens.get(cursor).text())) {
            if (cursor + 2 >= tokens.size() || !"]".equals(tokens.get(cursor + 2).text())) {
                return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                        "only fixed-size one-dimensional varying arrays are supported");
            }
            Integer parsedLength = integer(tokens.get(cursor + 1).text());
            if (parsedLength == null || parsedLength <= 0) {
                return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                        "varying array length must be a positive integer literal");
            }
            arrayLength = parsedLength;
            cursor += 3;
        }
        if (cursor >= tokens.size() || !";".equals(tokens.get(cursor).text())) {
            return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                    "comma declarations, interface blocks and complex declarators are unsupported");
        }
        if (location != null) {
            int occupiedComponents = locationComponentCount(type);
            if (occupiedComponents == 0 || arrayLength != 0) {
                return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                        "explicit locations currently support only non-array 32-bit scalar/vector varyings");
            }
            if (component + occupiedComponents > 4) {
                return Declaration.failed(Failure.UNSUPPORTED_DECLARATION, name,
                        "explicit component range crosses the declared location");
            }
        }
        return Declaration.success(new Varying(name, type, interpolation,
                arrayLength, location, component));
    }

    private static int find(List<GlslSourceTools.Token> tokens, int start, int end, String value) {
        for (int i = start; i < end; i++) if (value.equals(tokens.get(i).text())) return i;
        return -1;
    }

    private static Integer integer(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean isIdentifier(String value) {
        return !value.isEmpty() && (value.charAt(0) == '_' || Character.isLetter(value.charAt(0)));
    }

    private static boolean isSupportedType(String type) {
        return switch (type) {
            case "float", "double", "int", "uint", "bool",
                    "vec2", "vec3", "vec4", "dvec2", "dvec3", "dvec4",
                    "ivec2", "ivec3", "ivec4", "uvec2", "uvec3", "uvec4",
                    "bvec2", "bvec3", "bvec4",
                    "mat2", "mat3", "mat4", "mat2x2", "mat2x3", "mat2x4",
                    "mat3x2", "mat3x3", "mat3x4", "mat4x2", "mat4x3", "mat4x4",
                    "dmat2", "dmat3", "dmat4" -> true;
            default -> false;
        };
    }

    private static boolean isPrecision(String value) {
        return "highp".equals(value) || "mediump".equals(value) || "lowp".equals(value);
    }

    private static Result fail(Failure failure, String varying, String detail) {
        return new Result(failure, varying, detail);
    }

    private record ParseResult(List<Varying> varyings, Result failure) {
        static ParseResult success(List<Varying> values) {
            return new ParseResult(List.copyOf(values), null);
        }

        static ParseResult failed(Failure failure, String name, String detail) {
            return new ParseResult(List.of(), IrisFlywheelStageInterfaceValidator.fail(failure, name, detail));
        }
    }

    private record Declaration(Varying varying, Failure failure, String name, String detail) {
        static Declaration success(Varying varying) {
            return new Declaration(varying, null, varying.name(), null);
        }

        static Declaration failed(Failure failure, String name, String detail) {
            return new Declaration(null, failure, name, detail);
        }
    }
}
