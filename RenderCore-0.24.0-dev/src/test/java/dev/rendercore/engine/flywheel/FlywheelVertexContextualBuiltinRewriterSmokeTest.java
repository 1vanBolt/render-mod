package dev.rendercore.engine.flywheel;

/** Smoke test for context-dependent legacy Flywheel/Iris vertex built-ins. */
public final class FlywheelVertexContextualBuiltinRewriterSmokeTest {
    private FlywheelVertexContextualBuiltinRewriterSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                #version 400 compatibility
                void main() {
                    gl_Position = ftransform() + gl_Vertex;
                    vec4 lightUv = gl_MultiTexCoord1;
                    vec4 color = gl_Color;
                }
                """;

        String world = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                source, false, true);
        require(!world.contains("ftransform()"), "ftransform was not rewritten");
        require(world.contains("flw_viewProjection") && world.contains("flw_vertexPos"),
                "ftransform replacement is missing");
        require(!world.contains("gl_MultiTexCoord1"), "world light UV input was not rewritten");
        require(world.contains("flw_vertexLight") && world.contains("256.0"),
                "world light UV mapping is missing");
        require(world.contains("flw_vertexColor") && world.contains("_flw_ao"),
                "light-LUT color modulation is missing");

        String shadow = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                source, true, true);
        require(!shadow.contains("ftransform()"), "shadow ftransform was not rewritten");
        require(shadow.contains("gl_MultiTexCoord1"),
                "shadow path must preserve gl_MultiTexCoord1");
        require(!shadow.contains("_flw_ao"),
                "shadow path must not use the light-LUT color multiplier");

        String noLightLut = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                source, false, false);
        require(noLightLut.contains("flw_vertexColor"), "plain vertex color mapping is missing");
        require(!noLightLut.contains("_flw_ao"), "AO multiplier must be absent without light LUT");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
