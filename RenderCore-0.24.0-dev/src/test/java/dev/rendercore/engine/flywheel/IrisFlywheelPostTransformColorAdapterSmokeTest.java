package dev.rendercore.engine.flywheel;

/** Source fixtures for the post-Iris ColorModulator-preserving vertex color bridge. */
public final class IrisFlywheelPostTransformColorAdapterSmokeTest {
    private IrisFlywheelPostTransformColorAdapterSmokeTest() {
    }

    public static void main(String[] args) {
        preservesColorModulatorAndEntityPassthrough();
        preservesAlphaTestVariant();
        acceptsProgramsWithoutColorInput();
        detectsFlywheelAbiOnlyInGlobalDeclarations();
        rejectsMissingOrAmbiguousInputs();
    }

    private static void preservesColorModulatorAndEntityPassthrough() {
        String source = """
                #version 330 core
                out vec4 flw_vertexColor;
                in vec4 iris_Color;
                uniform vec4 iris_ColorModulator;
                out vec4 iris_vertexColor;
                void main() {
                    vec4 modulated = iris_Color * iris_ColorModulator;
                    iris_vertexColor = iris_Color;
                    gl_Position = vec4(modulated.xyz, 1.0);
                }
                """;
        var result = IrisFlywheelPostTransformColorAdapter.adapt(source, false);
        require(result.accepted(), "valid Iris/Flywheel color source should be accepted");
        require(!result.source().contains("in vec4 iris_Color;"),
                "Iris color input declaration must be removed");
        require(result.source().contains("flw_vertexColor * iris_ColorModulator"),
                "ColorModulator multiplication must be preserved");
        require(result.source().contains("iris_vertexColor = flw_vertexColor;"),
                "Iris entity/overlay passthrough must use Flywheel's raw effective vertex color");
        require(result.source().contains("uniform vec4 iris_ColorModulator;"),
                "Iris ColorModulator uniform must remain declared");
    }

    private static void preservesAlphaTestVariant() {
        String source = """
                #version 330 core
                out vec4 flw_vertexColor;
                in vec4 iris_Color;
                uniform vec4 iris_ColorModulator;
                void main() {
                    vec4 color = vec4((iris_Color * iris_ColorModulator).rgb, iris_ColorModulator.a);
                    gl_Position = color;
                }
                """;
        var result = IrisFlywheelPostTransformColorAdapter.adapt(source, false);
        require(result.accepted(), "alpha-test source should be accepted");
        require(result.source().contains(
                        "vec4((flw_vertexColor * iris_ColorModulator).rgb, iris_ColorModulator.a)"),
                "Iris alpha-test color modulation expression must remain structurally intact");
    }

    private static void preservesLightLutAoBeforeColorModulator() {
        String source = """
                #version 330 core
                out vec4 flw_vertexColor;
                in vec4 iris_Color;
                uniform vec4 iris_ColorModulator;
                uniform float _flw_ao;
                void main() {
                    gl_Position = iris_Color * iris_ColorModulator;
                }
                """;
        var result = IrisFlywheelPostTransformColorAdapter.adapt(source, true);
        require(result.accepted(), "light-LUT color source should be accepted when AO input exists");
        require(result.source().contains(
                        "flw_vertexColor * vec4(_flw_ao, _flw_ao, _flw_ao, 1.0) * iris_ColorModulator"),
                "AO modulation must remain before Iris ColorModulator");

        String missingAo = source.replace("uniform float _flw_ao;\n", "");
        require(IrisFlywheelPostTransformColorAdapter.adapt(missingAo, true).failure()
                        == IrisFlywheelPostTransformColorAdapter.Failure.MISSING_AO_INPUT,
                "light-LUT mode without AO input must fail closed");
    }

    private static void acceptsProgramsWithoutColorInput() {
        String source = """
                #version 330 core
                out vec4 flw_vertexColor;
                void main() {
                    gl_Position = vec4(0.0);
                }
                """;
        var result = IrisFlywheelPostTransformColorAdapter.adapt(source, false);
        require(result.accepted() && result.source().equals(source),
                "programs without Iris color input should pass unchanged");
    }

    private static void detectsFlywheelAbiOnlyInGlobalDeclarations() {
        String valid = """
                #version 330 core
                out vec4 flw_vertexPos;
                out vec4 flw_vertexColor;
                void main() { gl_Position = flw_vertexPos; }
                """;
        require(IrisFlywheelPostTransformColorAdapter.hasFlywheelVertexAbi(valid),
                "Flywheel vertex ABI outputs should activate the post-transform adapter");

        String commentOnly = """
                #version 330 core
                // out vec4 flw_vertexPos;
                void main() {}
                """;
        require(!IrisFlywheelPostTransformColorAdapter.hasFlywheelVertexAbi(commentOnly),
                "comment-only Flywheel ABI references must not activate the adapter");
    }

    private static void rejectsMissingOrAmbiguousInputs() {
        String missingFlywheel = """
                #version 330 core
                in vec4 iris_Color;
                void main() { gl_Position = iris_Color; }
                """;
        require(IrisFlywheelPostTransformColorAdapter.adapt(missingFlywheel, false).failure()
                        == IrisFlywheelPostTransformColorAdapter.Failure.MISSING_FLYWHEEL_VERTEX_COLOR_OUTPUT,
                "missing Flywheel color output must fail closed");

        String duplicateIris = """
                #version 330 core
                out vec4 flw_vertexColor;
                in vec4 iris_Color;
                in vec4 iris_Color;
                void main() { gl_Position = iris_Color; }
                """;
        require(IrisFlywheelPostTransformColorAdapter.adapt(duplicateIris, false).failure()
                        == IrisFlywheelPostTransformColorAdapter.Failure.DUPLICATE_IRIS_COLOR_INPUT,
                "duplicate Iris color declarations must fail closed");

        String referenceWithoutInput = """
                #version 330 core
                out vec4 flw_vertexColor;
                void main() { gl_Position = iris_Color; }
                """;
        require(IrisFlywheelPostTransformColorAdapter.adapt(referenceWithoutInput, false).failure()
                        == IrisFlywheelPostTransformColorAdapter.Failure.IRIS_COLOR_REFERENCE_WITHOUT_INPUT,
                "unbound Iris color reference must fail closed");

        String commentOnly = """
                #version 330 core
                out vec4 flw_vertexColor;
                // in vec4 iris_Color;
                void main() { gl_Position = vec4(0.0); }
                """;
        require(IrisFlywheelPostTransformColorAdapter.adapt(commentOnly, false).accepted(),
                "comment-only Iris color mention must not affect declaration matching");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
