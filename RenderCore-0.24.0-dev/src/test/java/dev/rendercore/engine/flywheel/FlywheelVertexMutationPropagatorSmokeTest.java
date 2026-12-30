package dev.rendercore.engine.flywheel;

/** Smoke test for mirroring Flywheel normal/UV mutations into Iris extended data. */
public final class FlywheelVertexMutationPropagatorSmokeTest {
    private FlywheelVertexMutationPropagatorSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                #version 400 compatibility
                void rotateVertex() {
                    v.normal = mat3(1.0) * v.normal;
                    v.texCoords = v.texCoords * 2.0;
                    float keepNormal = v.normalized;
                    vec2 keepUv = v.texCoordsExtra;
                }
                void main() {
                    rotateVertex();
                }
                """;

        String rewritten = FlywheelVertexMutationPropagator.propagate(source);
        require(rewritten.contains("_flw_at_tangent.xyz"),
                "normal mutation was not mirrored to extended tangent");
        require(rewritten.contains("_flw_mc_midTexCoord.xy"),
                "UV mutation was not mirrored to extended mid-UV");
        require(occurrences(rewritten, "_flw_at_tangent.xyz") >= 2,
                "mirrored tangent assignment should read and write the extended tangent");
        require(occurrences(rewritten, "_flw_mc_midTexCoord.xy") >= 2,
                "mirrored UV assignment should read and write extended mid-UV");
        require(rewritten.contains("v.normalized"),
                "prefix-related member v.normalized must remain untouched");
        require(rewritten.contains("v.texCoordsExtra"),
                "prefix-related member v.texCoordsExtra must remain untouched");

        expectFailure(() -> FlywheelVertexMutationPropagator.propagate("void main() {}"),
                "missing GLSL version must fail closed");
    }

    private static int occurrences(String source, String token) {
        int count = 0;
        int offset = 0;
        while ((offset = source.indexOf(token, offset)) >= 0) {
            count++;
            offset += token.length();
        }
        return count;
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
