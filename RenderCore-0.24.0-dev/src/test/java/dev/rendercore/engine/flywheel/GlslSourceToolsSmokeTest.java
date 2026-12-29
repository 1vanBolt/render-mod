package dev.rendercore.engine.flywheel;

import java.util.Map;

/** Checks conservative GLSL token handling without a third-party parser dependency. */
public final class GlslSourceToolsSmokeTest {
    private GlslSourceToolsSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                /* multi-line
                   comment */ #define KEEP gl_Vertex
                // gl_Vertex must remain in this comment
                const charText = "gl_Vertex";
                void main() {
                    vec4 position = gl_Vertex;
                    if (position.x > 0.0) {
                        position = ftransform ( );
                    }
                }
                """;

        String rewritten = GlslSourceTools.replaceIdentifiers(source, Map.of("gl_Vertex", "_flw_position"));
        require(rewritten.contains("vec4 position = _flw_position;"), "code identifiers must be rewritten");
        require(rewritten.contains("// gl_Vertex must remain"), "line comments must be preserved");
        require(rewritten.contains("\"gl_Vertex\""), "string literals must be preserved");
        require(rewritten.contains("#define KEEP gl_Vertex"), "preprocessor directives must be preserved");

        String calls = "vec4 ftransform(); void main() { gl_Position = ftransform ( ); }";
        String callRewritten = GlslSourceTools.replaceZeroArgumentCalls(calls, "ftransform", "flw_position");
        require(callRewritten.startsWith("vec4 ftransform();"),
                "function declarations must not be rewritten as calls");
        require(callRewritten.contains("gl_Position = flw_position;"),
                "zero-argument calls must be rewritten across whitespace");

        var main = GlslSourceTools.findMainFunction(source).orElseThrow();
        require(source.substring(main.start(), main.end()).startsWith("void main()"),
                "main function range must include its signature");
        require(main.body(source).contains("if (position.x > 0.0)"),
                "main body range must handle nested braces");

        require(GlslSourceTools.findMainFunction("void helper() {}").isEmpty(),
                "missing main function must fail closed");
        require(GlslSourceTools.findMainFunction("void main() {} void main(int x) {}").isEmpty(),
                "ambiguous multiple main definitions must fail closed");

        System.out.println("GlslSourceToolsSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
