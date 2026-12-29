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
        String customTypeDeclaration = "MyShaderType ftransform(); vec4 helper() { return ftransform(); } void main() { gl_Position = ftransform(); }";
        String customTypeRewritten = GlslSourceTools.replaceZeroArgumentCalls(
                customTypeDeclaration, "ftransform", "flw_position");
        require(customTypeRewritten.startsWith("MyShaderType ftransform();"),
                "function declarations with user-defined return types must be preserved");
        require(customTypeRewritten.contains("gl_Position = flw_position;"),
                "calls after return statements and assignments must still be rewritten");

        var main = GlslSourceTools.findMainFunction(source).orElseThrow();
        require(source.substring(main.start(), main.end()).startsWith("void main()"),
                "main function range must include its signature");
        require(main.body(source).contains("if (position.x > 0.0)"),
                "main body range must handle nested braces");
        String prefixed = GlslSourceTools.prependToMainBody(source, "    flw_init();\n").orElseThrow();
        require(GlslSourceTools.findMainFunction(prefixed).orElseThrow().body(prefixed).startsWith("    flw_init();"),
                "main-body prefix must be inserted inside main");
        String declarations = GlslSourceTools.insertBeforeMain(source, "vec3 flw_position;\n").orElseThrow();
        require(declarations.indexOf("vec3 flw_position;") < declarations.indexOf("void main()"),
                "declarations must be inserted before main");
        require(GlslSourceTools.removeMainFunction(source).orElseThrow().contains("const charText"),
                "main function removal must preserve surrounding source");
        require(!GlslSourceTools.removeMainFunction(source).orElseThrow().contains("vec4 position = gl_Vertex"),
                "main function removal must remove its body");
        String versioned = "#version 400 compatibility\n#extension GL_ARB_gpu_shader5 : enable\nvoid main() {}";
        String noVersion = GlslSourceTools.stripVersionDirective(versioned);
        require(!noVersion.contains("#version") && noVersion.contains("#extension"),
                "version stripping must preserve extension directives");

        require(GlslSourceTools.findMainFunction("void helper() {}").isEmpty(),
                "missing main function must fail closed");
        require(GlslSourceTools.findMainFunction("void main() {} void main(int x) {}").isEmpty(),
                "ambiguous multiple main definitions must fail closed");

        require(IrisFlywheelVertexSourcePreflight.inspect(
                        "#version 400 compatibility\nvoid main() { gl_Position = vec4(0.0); }").accepted(),
                "valid composed vertex shader must pass preflight");
        require(IrisFlywheelVertexSourcePreflight.inspect(
                        "void main() { gl_Position = vec4(0.0); }").failure()
                        == IrisFlywheelVertexSourcePreflight.Failure.MISSING_VERSION_DIRECTIVE,
                "missing version directive must fail closed");
        require(IrisFlywheelVertexSourcePreflight.inspect(
                        "#version 400 compatibility\nvoid helper() {}").failure()
                        == IrisFlywheelVertexSourcePreflight.Failure.MISSING_OR_AMBIGUOUS_MAIN,
                "missing main function must fail closed");
        require(IrisFlywheelVertexSourcePreflight.inspect(
                        "#version 400 compatibility\nvoid main() {} void main(int x) {}").failure()
                        == IrisFlywheelVertexSourcePreflight.Failure.MISSING_OR_AMBIGUOUS_MAIN,
                "ambiguous main functions must fail closed");
        require(IrisFlywheelVertexSourcePreflight.inspect(
                        "#version 400 compatibility\nvoid main() {}").failure()
                        == IrisFlywheelVertexSourcePreflight.Failure.MISSING_POSITION_OUTPUT,
                "missing gl_Position output must fail closed");

        var expectedLayout = new FlywheelExtendedVertexLayoutContract.Snapshot(
                52, 0, 12, 16, 24, 28, 32, 36, 44, 48);
        require(FlywheelExtendedVertexLayoutContract.validate(expectedLayout)
                        == FlywheelExtendedVertexLayoutContract.Failure.NONE,
                "expected Iris extended terrain layout must pass");
        require(FlywheelExtendedVertexLayoutContract.validate(
                        new FlywheelExtendedVertexLayoutContract.Snapshot(
                                53, 0, 12, 16, 24, 28, 32, 36, 44, 48))
                        == FlywheelExtendedVertexLayoutContract.Failure.STRIDE,
                "unexpected vertex stride must fail closed");
        require(FlywheelExtendedVertexLayoutContract.validate(
                        new FlywheelExtendedVertexLayoutContract.Snapshot(
                                52, 0, 12, 16, 24, 28, 33, 37, 45, 49))
                        == FlywheelExtendedVertexLayoutContract.Failure.MC_ENTITY,
                "shifted Iris extended attributes must fail closed");

        System.out.println("GlslSourceToolsSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
