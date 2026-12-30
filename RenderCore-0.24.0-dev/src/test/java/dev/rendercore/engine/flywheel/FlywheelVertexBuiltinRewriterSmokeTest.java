package dev.rendercore.engine.flywheel;

import java.util.Map;

/** Smoke test for the AST-backed legacy vertex input rewrite. */
public final class FlywheelVertexBuiltinRewriterSmokeTest {
    private FlywheelVertexBuiltinRewriterSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                #version 120
                // gl_Vertex in this comment must remain untouched.
                void main() {
                    vec4 position = gl_Vertex;
                    vec2 uv = gl_MultiTexCoord0.xy;
                    gl_Position = gl_ModelViewProjectionMatrix * position;
                }
                """;

        String rewritten = FlywheelVertexBuiltinRewriter.rewriteReferences(source, Map.of(
                "gl_Vertex", "flw_vertexPos",
                "gl_MultiTexCoord0", "vec4(flw_vertexTexCoord, 0.0, 1.0)"
        ));

        require(rewritten.contains("flw_vertexPos"), "vertex input reference was not rewritten");
        require(rewritten.contains("flw_vertexTexCoord") && rewritten.contains(".xy"),
                "texture-coordinate reference was not rewritten");
        require(!rewritten.contains("gl_Vertex"),
                "legacy vertex reference remains in executable source");
        require(!rewritten.contains("gl_MultiTexCoord0"),
                "legacy texture-coordinate reference remains in executable source");

        expectFailure(() -> FlywheelVertexBuiltinRewriter.rewriteReferences(
                "void main() {}", Map.of("gl_Vertex", "flw_vertexPos")),
                "missing #version must fail closed");
        expectFailure(() -> FlywheelVertexBuiltinRewriter.rewriteReferences(
                source, Map.of()), "empty replacement map must fail closed");

        String contextual = """
                #version 400 compatibility
                void main() {
                    vec4 lightA = gl_MultiTexCoord1;
                    vec4 lightB = gl_MultiTexCoord2;
                    vec4 color = gl_Color;
                    gl_Position = lightA + lightB + color;
                }
                """;
        String world = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(contextual, false, true);
        require(!world.contains("gl_MultiTexCoord1") && !world.contains("gl_MultiTexCoord2"),
                "world light coordinate aliases must both be rewritten");
        require(world.contains("flw_vertexColor * vec4(_flw_ao"),
                "world light-LUT color mapping should retain the AO expression at the low-level rewriter");

        String shadow = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(contextual, true, true);
        require(shadow.contains("gl_MultiTexCoord1") && shadow.contains("gl_MultiTexCoord2"),
                "shadow path must preserve both secondary coordinate aliases");
        require(shadow.contains("flw_vertexColor") && !shadow.contains("_flw_ao"),
                "shadow color mapping must not apply the world light-LUT AO multiplier");
    }

    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
        } catch (RuntimeException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
