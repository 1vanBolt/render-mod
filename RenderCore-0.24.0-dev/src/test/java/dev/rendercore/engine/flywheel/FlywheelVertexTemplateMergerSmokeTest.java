package dev.rendercore.engine.flywheel;

/** Smoke test for AST injection of Flywheel declarations and main-body statements. */
public final class FlywheelVertexTemplateMergerSmokeTest {
    private FlywheelVertexTemplateMergerSmokeTest() {
    }

    public static void main(String[] args) {
        String iris = """
                #version 400 compatibility
                void main() {
                    gl_Position = vec4(0.0);
                }
                """;
        String flywheel = """
                #version 400 compatibility
                uniform mat4 flw_viewProjection;
                vec4 flw_vertexPosition() {
                    return vec4(1.0);
                }
                void main() {
                    vec4 flw_vertexPos = flw_vertexPosition();
                    gl_Position = flw_viewProjection * flw_vertexPos;
                }
                """;

        String merged = FlywheelVertexTemplateMerger.mergeDeclarationsAndMainBody(iris, flywheel);
        require(merged.contains("uniform mat4 flw_viewProjection"),
                "Flywheel global declaration was not injected");
        require(merged.contains("flw_vertexPosition"),
                "Flywheel helper function was not injected");
        require(merged.contains("flw_vertexPos"),
                "Flywheel main body was not prepended");
        require(merged.indexOf("flw_vertexPos") < merged.lastIndexOf("gl_Position"),
                "Flywheel body should be prepended before Iris main statements");

        expectFailure(() -> FlywheelVertexTemplateMerger.mergeDeclarationsAndMainBody(
                iris, "void main() {}"), "template without #version must fail closed");
        expectFailure(() -> FlywheelVertexTemplateMerger.mergeDeclarationsAndMainBody(
                iris, "#version 400 compatibility\nvec4 helper() { return vec4(0.0); }"),
                "template without main must fail closed");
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
