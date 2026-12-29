package dev.rendercore.engine.flywheel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Small dependency-free GLSL lexical tools for conservative shader-source adaptation.
 *
 * <p>This is intentionally not a GLSL parser or semantic validator. It preserves
 * source formatting and only rewrites exact identifier/call tokens. Complex source
 * shapes must be rejected by higher-level transformation code rather than guessed.</p>
 */
public final class GlslSourceTools {
    private GlslSourceTools() {
    }

    public enum TokenKind {
        IDENTIFIER,
        SYMBOL,
        LITERAL
    }

    public record Token(TokenKind kind, String text, int start, int end) {
    }

    public record MainFunction(int start, int openBraceStart, int bodyStart,
                               int bodyEnd, int end) {
        public String body(String source) {
            return source.substring(bodyStart, bodyEnd);
        }
    }

    public static List<Token> tokenize(String source) {
        if (source == null) throw new IllegalArgumentException("source must not be null");
        ArrayList<Token> tokens = new ArrayList<>();
        int length = source.length();
        int index = 0;
        boolean lineHasNonWhitespace = false;

        while (index < length) {
            char current = source.charAt(index);

            if (current == '\n' || current == '\r') {
                lineHasNonWhitespace = false;
                index++;
                continue;
            }
            if (Character.isWhitespace(current)) {
                index++;
                continue;
            }

            if (current == '/' && index + 1 < length && source.charAt(index + 1) == '/') {
                index = skipLineComment(source, index + 2);
                continue;
            }
            if (current == '/' && index + 1 < length && source.charAt(index + 1) == '*') {
                int commentStart = index;
                index = skipBlockComment(source, index + 2);
                if (source.substring(commentStart, index).indexOf('\n') >= 0
                        || source.substring(commentStart, index).indexOf('\r') >= 0) {
                    lineHasNonWhitespace = false;
                }
                continue;
            }
            if (current == '#' && !lineHasNonWhitespace) {
                index = skipDirective(source, index + 1);
                lineHasNonWhitespace = false;
                continue;
            }

            int start = index;
            if (isIdentifierStart(current)) {
                index++;
                while (index < length && isIdentifierPart(source.charAt(index))) index++;
                tokens.add(new Token(TokenKind.IDENTIFIER, source.substring(start, index), start, index));
            } else if (current == '"' || current == '\'') {
                index = skipQuotedLiteral(source, index, current);
                tokens.add(new Token(TokenKind.LITERAL, source.substring(start, index), start, index));
            } else if (Character.isDigit(current)) {
                index++;
                while (index < length) {
                    char next = source.charAt(index);
                    if (Character.isLetterOrDigit(next) || next == '.' || next == '_') index++;
                    else break;
                }
                tokens.add(new Token(TokenKind.LITERAL, source.substring(start, index), start, index));
            } else {
                index++;
                tokens.add(new Token(TokenKind.SYMBOL, source.substring(start, index), start, index));
            }
            lineHasNonWhitespace = true;
        }

        return List.copyOf(tokens);
    }

    public static Optional<MainFunction> findMainFunction(String source) {
        List<Token> tokens = tokenize(source);
        MainFunction found = null;

        for (int i = 0; i + 2 < tokens.size(); i++) {
            Token returnType = tokens.get(i);
            Token name = tokens.get(i + 1);
            Token openParen = tokens.get(i + 2);
            if (returnType.kind() != TokenKind.IDENTIFIER || !"void".equals(returnType.text())
                    || name.kind() != TokenKind.IDENTIFIER || !"main".equals(name.text())
                    || !"(".equals(openParen.text())) {
                continue;
            }

            int closeParen = findMatching(tokens, i + 2, "(", ")");
            if (closeParen < 0 || closeParen + 1 >= tokens.size()
                    || !"{".equals(tokens.get(closeParen + 1).text())) {
                continue;
            }

            int closeBrace = findMatching(tokens, closeParen + 1, "{", "}");
            if (closeBrace < 0) return Optional.empty();

            MainFunction candidate = new MainFunction(returnType.start(),
                    tokens.get(closeParen + 1).start(),
                    tokens.get(closeParen + 1).end(),
                    tokens.get(closeBrace).start(),
                    tokens.get(closeBrace).end());
            if (found != null) return Optional.empty();
            found = candidate;
        }
        return Optional.ofNullable(found);
    }

    public static String replaceIdentifiers(String source, Map<String, String> replacements) {
        if (source == null || replacements == null || replacements.isEmpty()) return source;
        List<Token> tokens = tokenize(source);
        StringBuilder output = new StringBuilder(source.length());
        int cursor = 0;
        for (Token token : tokens) {
            if (token.kind() != TokenKind.IDENTIFIER) continue;
            String replacement = replacements.get(token.text());
            if (replacement == null) continue;
            output.append(source, cursor, token.start());
            output.append(replacement);
            cursor = token.end();
        }
        if (cursor == 0) return source;
        output.append(source, cursor, source.length());
        return output.toString();
    }

    public static String replaceZeroArgumentCalls(String source, String functionName, String replacement) {
        if (source == null || functionName == null || replacement == null) return source;
        List<Token> tokens = tokenize(source);
        StringBuilder output = new StringBuilder(source.length());
        int cursor = 0;
        boolean changed = false;

        for (int i = 0; i + 2 < tokens.size(); i++) {
            Token name = tokens.get(i);
            if (name.kind() != TokenKind.IDENTIFIER || !functionName.equals(name.text())
                    || !"(".equals(tokens.get(i + 1).text())
                    || !")".equals(tokens.get(i + 2).text())) {
                continue;
            }
            Token close = tokens.get(i + 2);
            if (name.start() < cursor) continue;
            if (i > 0 && isTypeName(tokens.get(i - 1).text())) continue;
            output.append(source, cursor, name.start());
            output.append(replacement);
            cursor = close.end();
            changed = true;
            i += 2;
        }

        if (!changed) return source;
        output.append(source, cursor, source.length());
        return output.toString();
    }

    public static Optional<String> removeMainFunction(String source) {
        if (source == null) return Optional.empty();
        Optional<MainFunction> main = findMainFunction(source);
        if (main.isEmpty()) return Optional.empty();
        MainFunction range = main.get();
        return Optional.of(source.substring(0, range.start()) + source.substring(range.end()));
    }

    public static Optional<String> prependToMainBody(String source, String prefix) {
        if (source == null || prefix == null) return Optional.empty();
        Optional<MainFunction> main = findMainFunction(source);
        if (main.isEmpty()) return Optional.empty();
        int insertionPoint = main.get().bodyStart();
        return Optional.of(source.substring(0, insertionPoint) + prefix + source.substring(insertionPoint));
    }

    public static Optional<String> insertBeforeMain(String source, String declarations) {
        if (source == null || declarations == null) return Optional.empty();
        Optional<MainFunction> main = findMainFunction(source);
        if (main.isEmpty()) return Optional.empty();
        int insertionPoint = main.get().start();
        return Optional.of(source.substring(0, insertionPoint) + declarations + source.substring(insertionPoint));
    }

    /** Removes the first #version directive while preserving the surrounding line endings. */
    public static String stripVersionDirective(String source) {
        if (source == null) return null;
        int lineStart = 0;
        while (lineStart < source.length()) {
            int lineEnd = lineStart;
            while (lineEnd < source.length() && source.charAt(lineEnd) != '\n'
                    && source.charAt(lineEnd) != '\r') {
                lineEnd++;
            }
            String line = source.substring(lineStart, lineEnd).trim();
            if (line.startsWith("#version")
                    && (line.length() == 8 || Character.isWhitespace(line.charAt(8)))) {
                int afterLine = lineEnd;
                if (afterLine < source.length() && source.charAt(afterLine) == '\r') afterLine++;
                if (afterLine < source.length() && source.charAt(afterLine) == '\n') afterLine++;
                return source.substring(0, lineStart) + source.substring(afterLine);
            }
            lineStart = lineEnd;
            while (lineStart < source.length()
                    && (source.charAt(lineStart) == '\n' || source.charAt(lineStart) == '\r')) {
                lineStart++;
            }
        }
        return source;
    }

    private static boolean isTypeName(String token) {
        return switch (token) {
            case "void", "bool", "int", "uint", "float", "double",
                    "vec2", "vec3", "vec4", "ivec2", "ivec3", "ivec4",
                    "uvec2", "uvec3", "uvec4", "bvec2", "bvec3", "bvec4",
                    "mat2", "mat3", "mat4", "dvec2", "dvec3", "dvec4" -> true;
            default -> false;
        };
    }

    private static int findMatching(List<Token> tokens, int openIndex, String open, String close) {
        int depth = 0;
        for (int i = openIndex; i < tokens.size(); i++) {
            String text = tokens.get(i).text();
            if (open.equals(text)) depth++;
            else if (close.equals(text) && --depth == 0) return i;
        }
        return -1;
    }

    private static int skipLineComment(String source, int index) {
        while (index < source.length() && source.charAt(index) != '\n' && source.charAt(index) != '\r') index++;
        return index;
    }

    private static int skipBlockComment(String source, int index) {
        while (index + 1 < source.length()) {
            if (source.charAt(index) == '*' && source.charAt(index + 1) == '/') return index + 2;
            index++;
        }
        return source.length();
    }

    private static int skipDirective(String source, int index) {
        while (index < source.length()) {
            int lineEnd = index;
            while (lineEnd < source.length() && source.charAt(lineEnd) != '\n' && source.charAt(lineEnd) != '\r') {
                lineEnd++;
            }
            int last = lineEnd - 1;
            while (last >= index && (source.charAt(last) == ' ' || source.charAt(last) == '\t')) last--;
            boolean continued = last >= index && source.charAt(last) == '\\';
            if (!continued) return lineEnd;
            index = lineEnd;
            while (index < source.length() && (source.charAt(index) == '\n' || source.charAt(index) == '\r')) index++;
        }
        return source.length();
    }

    private static int skipQuotedLiteral(String source, int index, char quote) {
        index++;
        while (index < source.length()) {
            char current = source.charAt(index++);
            if (current == '\\' && index < source.length()) {
                index++;
            } else if (current == quote) {
                break;
            }
        }
        return index;
    }

    private static boolean isIdentifierStart(char value) {
        return value == '_' || Character.isLetter(value);
    }

    private static boolean isIdentifierPart(char value) {
        return value == '_' || Character.isLetterOrDigit(value);
    }
}
