package dev.rendercore.engine.flywheel;

/** Exercises the isolated GLSL AST insertion prototype without enabling rendering. */
public final class IrisFragmentAstComposerSmokeTest {
    private IrisFragmentAstComposerSmokeTest() {
    }

    public static void main(String[] args) {
        var missing = IrisFragmentAstComposer.injectProbe(null);
        require(!missing.accepted(), "missing source must be rejected");
        require(missing.failure() == IrisFragmentAstComposer.Failure.MISSING_FRAGMENT_SOURCE,
                "missing source should report its dedicated failure");

        var missingVersion = IrisFragmentAstComposer.injectProbe(
                "out vec4 fragColor; void main() { fragColor = vec4(1.0); }");
        require(!missingVersion.accepted(), "source without #version must be rejected");
        require(missingVersion.failure() == IrisFragmentAstComposer.Failure.MISSING_VERSION_DIRECTIVE,
                "source without #version should report MISSING_VERSION_DIRECTIVE");

        String fixture = """
                #version 330
                uniform sampler2D gtexture;
                in vec2 texCoord;
                layout(location = 0) out vec4 fragColor;
                void helperExisting() {
                    fragColor = vec4(0.0);
                }
                void main() {
                    fragColor = texture(gtexture, texCoord);
                }
                """;
        var composed = IrisFragmentAstComposer.injectProbe(fixture);
        require(composed.accepted(), "single-main fragment fixture should accept AST probe: " + composed.failure());
        require(composed.source().contains("void _rendercore_flywheel_fragment_hook()"),
                "AST output must contain the injected helper definition");
        require(composed.source().contains("_rendercore_flywheel_fragment_hook();"),
                "AST output must contain the helper invocation");
        require(composed.source().contains("layout") && composed.source().contains("location")
                        && composed.source().contains("fragColor"),
                "shaderpack output declaration must be retained");
        require(composed.source().contains("texture") && composed.source().contains("gtexture")
                        && composed.source().contains("texCoord"),
                "original fragment body and sampler references must be retained");

        String directives = """
                #version 330
                #extension GL_ARB_shading_language_420pack : enable
                #define RC_AST_SCALE 0.75
                out vec4 fragColor;
                void main() {
                    fragColor = vec4(RC_AST_SCALE);
                }
                """;
        var directiveResult = IrisFragmentAstComposer.injectProbe(directives);
        require(directiveResult.accepted(),
                "preprocessor directive fixture should survive AST round trip: " + directiveResult.failure());
        require(directiveResult.source().contains("#extension GL_ARB_shading_language_420pack : enable"),
                "extension directive must survive AST printing");
        require(directiveResult.source().contains("#define RC_AST_SCALE 0.75"),
                "macro definition must survive AST printing");
        require(directiveResult.source().contains("RC_AST_SCALE"),
                "macro use in original main body must survive AST printing");

        String duplicateMain = """
                #version 330
                out vec4 fragColor;
                void main() { fragColor = vec4(0.0); }
                void main(int ignored) { fragColor = vec4(1.0); }
                """;
        var duplicate = IrisFragmentAstComposer.injectProbe(duplicateMain);
        require(!duplicate.accepted(), "multiple main definitions must be rejected");
        require(duplicate.failure() == IrisFragmentAstComposer.Failure.EXPECTED_SINGLE_MAIN,
                "multiple main definitions should report EXPECTED_SINGLE_MAIN");

        String collision = """
                #version 330
                out vec4 fragColor;
                void _rendercore_flywheel_fragment_hook() {}
                void main() { fragColor = vec4(1.0); }
                """;
        var colliding = IrisFragmentAstComposer.injectProbe(collision);
        require(!colliding.accepted(), "existing helper name must be rejected");
        require(colliding.failure() == IrisFragmentAstComposer.Failure.HELPER_NAME_COLLISION,
                "helper collision should be explicit");

        System.out.println("Iris fragment AST composer smoke test passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
