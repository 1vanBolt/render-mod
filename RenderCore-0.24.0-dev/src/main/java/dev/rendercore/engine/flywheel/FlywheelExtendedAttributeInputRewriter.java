package dev.rendercore.engine.flywheel;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts Flywheel's packed extended vertex input from an integer shader
 * attribute to a specification-matched floating-point attribute.
 *
 * <p>The vertex buffer stores midpoint UV as two raw floats and tangent /
 * mid-block as packed 32-bit integer bit patterns. A float attribute pointer
 * exposes those same bytes as vec4 values; floatBitsToInt recovers the packed
 * integer lanes without relying on an integer/float attribute type mismatch.</p>
 *
 * <p>This is a deliberately narrow rewrite of the known Flywheel extended
 * vertex input template. Every expected declaration/expression must occur
 * exactly once. Unknown template revisions fail closed.</p>
 */
public final class FlywheelExtendedAttributeInputRewriter {
    private static final Pattern EXTENDED_INPUT = Pattern.compile(
            "(?m)(^\\s*layout\\s*\\(\\s*location\\s*=\\s*5\\s*\\)\\s*in\\s*)ivec4(\\s+_flw_aExtended\\s*;)");
    private static final Pattern MID_UV = Pattern.compile(
            "\\bintBitsToFloat\\s*\\(\\s*_flw_aExtended\\s*\\.\\s*xy\\s*\\)");
    private static final Pattern TANGENT = Pattern.compile(
            "\\bint\\s+pTangent\\s*=\\s*_flw_aExtended\\s*\\.\\s*z\\s*;");
    private static final Pattern MID_BLOCK = Pattern.compile(
            "\\bint\\s+pMidBlock\\s*=\\s*_flw_aExtended\\s*\\.\\s*w\\s*;");

    private FlywheelExtendedAttributeInputRewriter() {
    }

    public static String rewrite(String preprocessedFlywheelTemplate) {
        Objects.requireNonNull(preprocessedFlywheelTemplate, "preprocessedFlywheelTemplate");
        String source = preprocessedFlywheelTemplate;

        source = replaceExactlyOnce(EXTENDED_INPUT, source, "$1vec4$2", "extended ivec4 input declaration");
        source = replaceExactlyOnce(MID_UV, source, "_flw_aExtended.xy", "mid-UV bit reinterpretation");
        source = replaceExactlyOnce(TANGENT, source,
                "int pTangent = floatBitsToInt(_flw_aExtended.z);", "packed tangent input");
        source = replaceExactlyOnce(MID_BLOCK, source,
                "int pMidBlock = floatBitsToInt(_flw_aExtended.w);", "packed mid-block input");

        if (Pattern.compile("\\bivec4\\s+_flw_aExtended\\b").matcher(source).find()
                || Pattern.compile("\\bintBitsToFloat\\s*\\(\\s*_flw_aExtended\\s*\\.\\s*xy").matcher(source).find()) {
            throw new IllegalArgumentException("extended input rewrite left an incompatible integer input expression");
        }
        return source;
    }

    private static String replaceExactlyOnce(Pattern pattern, String source,
                                             String replacement, String description) {
        Matcher matcher = pattern.matcher(source);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Flywheel template missing " + description);
        }
        int start = matcher.start();
        int end = matcher.end();
        if (matcher.find()) {
            throw new IllegalArgumentException("Flywheel template contains multiple " + description + " matches");
        }
        return source.substring(0, start) + matcher.replaceFirst(Matcher.quoteReplacement(replacement))
                .substring(start, source.length() - (source.length() - end));
    }
}
