package dev.rendercore.engine.flywheel;

/** Contract test for the portable float-based Flywheel extended vertex input. */
public final class FlywheelExtendedAttributeInputRewriterSmokeTest {
    private FlywheelExtendedAttributeInputRewriterSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                #version 150
                layout(location = 5) in ivec4 _flw_aExtended;

                void _flw_layoutVertex() {
                    _flw_mc_midTexCoord = vec4(intBitsToFloat(_flw_aExtended.xy), 0.0, 1.0);
                    int pTangent = _flw_aExtended.z;
                    int pMidBlock = _flw_aExtended.w;
                }
                """;

        String rewritten = FlywheelExtendedAttributeInputRewriter.rewrite(source);
        require(rewritten.contains("layout(location = 5) in vec4 _flw_aExtended;"),
                "extended input must become vec4");
        require(rewritten.contains("_flw_mc_midTexCoord = vec4(_flw_aExtended.xy, 0.0, 1.0);"),
                "mid-UV floats must be consumed directly");
        require(rewritten.contains("int pTangent = floatBitsToInt(_flw_aExtended.z);"),
                "tangent bits must be recovered explicitly");
        require(rewritten.contains("int pMidBlock = floatBitsToInt(_flw_aExtended.w);"),
                "mid-block bits must be recovered explicitly");
        require(!rewritten.contains("ivec4 _flw_aExtended"),
                "no integer input declaration may remain");

        expectFailure(() -> FlywheelExtendedAttributeInputRewriter.rewrite(
                source.replace("int pTangent = _flw_aExtended.z;",
                        "int pTangent = _flw_aExtended.z; int pTangent2 = _flw_aExtended.z;")),
                "ambiguous duplicate tangent expression must fail closed");
        expectFailure(() -> FlywheelExtendedAttributeInputRewriter.rewrite(
                source.replace("int pMidBlock = _flw_aExtended.w;", "")),
                "unknown template without mid-block expression must fail closed");
    }

    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
