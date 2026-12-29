package dev.rendercore.engine.flywheel;

import java.util.Map;

/** Dependency-light smoke test for the AST-backed legacy vertex input rewrite. */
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
        require(rewritten.contains("vec4(flw_vertexTexCoord, 0.0, 1.0).xy"),
                "texture-coordinate reference was not rewritten");
        require(rewritten.contains("// gl_Vertex in this comment must remain untouched."),
                "comment text was modified");
        require(!rewritten.contains("position = gl_Vertex"),
                "legacy vertex reference remains in executable source");

        expectFailure(() -> FlywheelVertexBuiltinRewriter.rewriteReferences(
                "void main() {}", Map.of("gl_Vertex", "flw_vertexPos")),
                "missing #version must fail closed");
        expectFailure(() -> FlywheelVertexBuiltinRewriter.rewriteReferences(
                source, Map.of()), "empty replacement map must fail closed");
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
