package dev.rendercore.engine.flywheel;

/** Integration smoke test for the composed, fail-closed Iris/Flywheel source pipeline. */
public final class FlywheelIrisVertexSourcePipelineSmokeTest {
    private FlywheelIrisVertexSourcePipelineSmokeTest() {
    }

    public static void main(String[] args) {
        String iris = """
                #version 400 compatibility
                in vec4 at_tangent;
                in vec3 at_midBlock;
                in vec2 mc_Entity;
                in vec2 mc_midTexCoord;
                void main() {
                    vec4 position = gl_Vertex;
                    vec4 baseUv = gl_MultiTexCoord0;
                    vec4 lightUv = gl_MultiTexCoord1;
                    vec4 lightUvAlias = gl_MultiTexCoord2;
                    vec3 normal = gl_Normal;
                    gl_Position = position + baseUv + lightUv + vec4(normal, 0.0)
                            + lightUvAlias + at_tangent + vec4(at_midBlock, 0.0)
                            + vec4(mc_Entity, 0.0, 0.0) + vec4(mc_midTexCoord, 0.0, 0.0);
                }
                """;

        String flywheel = """
                #version 400 compatibility
                uniform mat4 flw_viewProjection;
                vec4 flw_vertexPos;
                vec2 flw_vertexTexCoord;
                vec3 flw_vertexNormal;
                vec4 flw_vertexColor;
                vec2 flw_vertexLight;
                float _flw_ao;
                vec4 _flw_at_tangent;
                vec4 _flw_at_midBlock;
                vec4 _flw_mc_midTexCoord;
                vec4 _flw_v_mc_Entity;
                layout(location = 5) in ivec4 _flw_aExtended;
                void _flw_layoutVertex() {
                    _flw_mc_midTexCoord = vec4(intBitsToFloat(_flw_aExtended.xy), 0.0, 1.0);
                    int pTangent = _flw_aExtended.z;
                    int pMidBlock = _flw_aExtended.w;
                }
                struct FlwVertex {
                    vec3 normal;
                    vec2 texCoords;
                };
                FlwVertex v;
                void mutateVertex() {
                    v.normal = mat3(1.0) * v.normal;
                    v.texCoords = v.texCoords * 2.0;
                }
                void main() {
                    mutateVertex();
                    gl_Position = flw_viewProjection * flw_vertexPos;
                }
                """;

        FlywheelIrisVertexSourcePipeline.Result result =
                FlywheelIrisVertexSourcePipeline.compose(
                        iris, flywheel,
                        new FlywheelIrisVertexSourcePipeline.Options(false, true));
        String composed = result.source();

        require(composed.contains("_flw_at_tangent.xyz"),
                "Flywheel normal mutation was not propagated");
        require(composed.contains("_flw_mc_midTexCoord.xy"),
                "Flywheel UV mutation was not propagated");
        require(composed.contains("_flw_v_mc_Entity.xy"),
                "Iris mc_Entity was not adapted");
        require(composed.contains("flw_vertexLight"),
                "world light UV builtin was not adapted");
        require(!composed.contains("gl_MultiTexCoord2"),
                "world MultiTexCoord2 alias must use effective Flywheel instance light");
        require(composed.contains("layout(location = 5) in vec4 _flw_aExtended;"),
                "extended input was not converted to a float attribute");
        require(composed.contains("floatBitsToInt(_flw_aExtended.z)"),
                "packed tangent was not recovered from float bits");
        require(composed.contains("floatBitsToInt(_flw_aExtended.w)"),
                "packed mid-block was not recovered from float bits");
        require(!composed.contains("intBitsToFloat(_flw_aExtended.xy)"),
                "mid-UV should be consumed directly as float");
        require(!composed.contains("gl_Color"),
                "color modulation source must not enter the composed path");
        require(!composed.contains("in vec4 at_tangent"),
                "original Iris extended attribute declaration remains");
        require(result.originalExtendedDimensions().get("at_tangent") == 4,
                "original extended attribute dimensions were not preserved");
        require(IrisFlywheelVertexSourcePreflight.inspect(composed).accepted(),
                "composed source failed final preflight");

        FlywheelIrisVertexSourcePipeline.Result shadow =
                FlywheelIrisVertexSourcePipeline.compose(
                        iris, flywheel,
                        new FlywheelIrisVertexSourcePipeline.Options(true, true));
        require(shadow.source().contains("gl_MultiTexCoord1")
                        && shadow.source().contains("gl_MultiTexCoord2"),
                "shadow path must preserve both shaderpack secondary texture coordinates");
        require(!compact(shadow.source()).contains("flw_vertexColor*vec4(_flw_ao"),
                "shadow path must not use the light-LUT AO multiplier");

        expectFailure(() -> FlywheelIrisVertexSourcePipeline.compose(
                iris, "void main() {}", new FlywheelIrisVertexSourcePipeline.Options(false, false)),
                "unpreprocessed/malformed Flywheel source must fail closed");

        String colorSource = """
                #version 400 compatibility
                void main() {
                    vec4 color = gl_Color;
                    gl_Position = gl_Vertex + color;
                }
                """;
        String colorComposed = FlywheelIrisVertexSourcePipeline.compose(
                colorSource, flywheel, new FlywheelIrisVertexSourcePipeline.Options(false, true)).source();
        require(colorComposed.contains("gl_Color"),
                "legacy gl_Color must reach Iris TransformPatcher unchanged for ColorModulator preservation");
        require(colorComposed.contains("rendercore_flywheel_light_lut_enabled"),
                "light-LUT option must be carried through the Iris transform boundary");

        String alreadyTransformed = iris.replace("gl_MultiTexCoord0", "iris_UV0");
        expectFailure(() -> FlywheelIrisVertexSourcePipeline.compose(
                alreadyTransformed, flywheel, new FlywheelIrisVertexSourcePipeline.Options(false, true)),
                "already Iris-transformed source must be rejected");
    }

    private static String compact(String source) {
        return source.replaceAll("\\s+", "");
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
