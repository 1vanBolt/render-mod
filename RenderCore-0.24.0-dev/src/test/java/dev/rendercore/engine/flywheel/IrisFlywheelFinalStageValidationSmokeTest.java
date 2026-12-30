package dev.rendercore.engine.flywheel;

/** End-to-end source fixtures for the post-Iris color adapter and stage-pair validator. */
public final class IrisFlywheelFinalStageValidationSmokeTest {
    private IrisFlywheelFinalStageValidationSmokeTest() {
    }

    public static void main(String[] args) {
        validatesFinalTransformedPairAfterColorRebinding();
        rejectsBrokenFinalStagePair();
    }

    private static void validatesFinalTransformedPairAfterColorRebinding() {
        String vertex = """
                #version 330 core
                out vec4 flw_vertexColor;
                in vec4 iris_Color;
                uniform vec4 iris_ColorModulator;
                out vec2 texCoord;
                out vec4 iris_vertexColor;
                void main() {
                    texCoord = vec2(0.5);
                    iris_vertexColor = iris_Color;
                    gl_Position = iris_Color * iris_ColorModulator;
                }
                """;
        String fragment = """
                #version 330 core
                in vec2 texCoord;
                in vec4 iris_vertexColor;
                out vec4 fragColor;
                void main() {
                    fragColor = vec4(texCoord, iris_vertexColor.r, 1.0);
                }
                """;
        var adapted = IrisFlywheelPostTransformColorAdapter.adapt(vertex, false);
        require(adapted.accepted(), "Iris color adapter should accept the transformed vertex stage");
        var interfaceResult = IrisFlywheelStageInterfaceValidator.inspect(adapted.source(), fragment);
        require(interfaceResult.accepted(),
                "final transformed stage pair should link at the source-contract level: "
                        + interfaceResult.failure() + " " + interfaceResult.detail());
        require(adapted.source().contains("iris_vertexColor = flw_vertexColor;"),
                "Iris entity color varying must be sourced from Flywheel vertex color");
    }

    private static void rejectsBrokenFinalStagePair() {
        String vertex = """
                #version 330 core
                out vec4 flw_vertexColor;
                out vec2 texCoord;
                void main() { texCoord = vec2(0.0); gl_Position = vec4(0.0); }
                """;
        String fragment = """
                #version 330 core
                in vec3 texCoord;
                out vec4 fragColor;
                void main() { fragColor = vec4(texCoord, 1.0); }
                """;
        var result = IrisFlywheelStageInterfaceValidator.inspect(vertex, fragment);
        require(result.failure() == IrisFlywheelStageInterfaceValidator.Failure.TYPE_MISMATCH,
                "final stage type mismatch must be rejected before the GL link");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
