package dev.rendercore.engine.flywheel;

/** Source-level fixtures for the restricted final-stage varying validator. */
public final class IrisFlywheelStageInterfaceValidatorSmokeTest {
    private IrisFlywheelStageInterfaceValidatorSmokeTest() {
    }

    public static void main(String[] args) {
        String vertex = """
                #version 330
                out vec2 texCoord;
                flat out ivec2 entityId;
                layout(location = 3, component = 0) noperspective out vec3 customData;
                void main() { gl_Position = vec4(0.0); }
                """;
        String fragment = """
                #version 330
                in vec2 texCoord;
                flat in ivec2 entityId;
                layout(component = 0, location = 3) noperspective in vec3 customData;
                out vec4 color;
                void main() { color = vec4(texCoord, float(entityId.x), 1.0); }
                """;
        require(IrisFlywheelStageInterfaceValidator.inspect(vertex, fragment).accepted(),
                "matching smooth, flat integer and explicit-location varyings should pass");

        String disjointComponentsVertex = """
                #version 330
                layout(location = 0, component = 0) out vec2 low;
                layout(location = 0, component = 2) out vec2 high;
                void main() { gl_Position = vec4(0.0); }
                """;
        String disjointComponentsFragment = """
                #version 330
                layout(location = 0, component = 0) in vec2 low;
                layout(location = 0, component = 2) in vec2 high;
                void main() {}
                """;
        require(IrisFlywheelStageInterfaceValidator.inspect(
                        disjointComponentsVertex, disjointComponentsFragment).accepted(),
                "non-overlapping explicit component ranges in one location should pass");

        expect(IrisFlywheelStageInterfaceValidator.Failure.LOCATION_OVERLAP,
                """
                #version 330
                layout(location = 0, component = 0) out vec3 wide;
                layout(location = 0, component = 2) out float overlap;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0, component = 0) in vec3 wide;
                layout(location = 0, component = 2) in float overlap;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                layout(location = 0) out dvec3 wide;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0) in dvec3 wide;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.LOCATION_OVERLAP,
                """
                #version 330
                out vec2 first;
                out vec2 second;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0) in vec2 first;
                layout(location = 0) in vec2 second;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.MISSING_VERTEX_OUTPUT,
                """
                #version 330
                out vec2 uv;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                in vec2 missing;
                void main() {}
                """);
        expect(IrisFlywheelStageInterfaceValidator.Failure.TYPE_MISMATCH,
                """
                #version 330
                out vec3 value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                in vec2 value;
                void main() {}
                """);
        expect(IrisFlywheelStageInterfaceValidator.Failure.INTERPOLATION_MISMATCH,
                """
                #version 330
                flat out int value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                smooth in int value;
                void main() {}
                """);
        expect(IrisFlywheelStageInterfaceValidator.Failure.INTEGER_VARYING_REQUIRES_FLAT,
                """
                #version 330
                smooth out ivec2 value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                smooth in ivec2 value;
                void main() {}
                """);
        expect(IrisFlywheelStageInterfaceValidator.Failure.ARRAY_MISMATCH,
                """
                #version 330
                out vec2 values[2];
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                in vec2 values[3];
                void main() {}
                """);
        expect(IrisFlywheelStageInterfaceValidator.Failure.LOCATION_MISMATCH,
                """
                #version 330
                layout(location = 2) out vec2 value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 4) in vec2 value;
                void main() {}
                """);
        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                out Block { vec4 value; } blockValue;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                in vec2 value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.DUPLICATE_LAYOUT_QUALIFIER,
                """
                #version 330
                layout(location = 0, location = 1) out vec2 value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0) in vec2 value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.DUPLICATE_LAYOUT_QUALIFIER,
                """
                #version 330
                layout(location = 0, component = 0, component = 1) out vec2 value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0, component = 0) in vec2 value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                layout() out float value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout() in float value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                layout(location = 0,) out float value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0) in float value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                layout(location = -1) out float value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = -1) in float value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                layout(location = 0, component = -1) out float value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(location = 0, component = -1) in float value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.UNSUPPORTED_DECLARATION,
                """
                #version 330
                layout(component = 0) out float value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                layout(component = 0) in float value;
                void main() {}
                """);

        expect(IrisFlywheelStageInterfaceValidator.Failure.DUPLICATE_INTERPOLATION_QUALIFIER,
                """
                #version 330
                flat noperspective out vec2 value;
                void main() { gl_Position = vec4(0.0); }
                """,
                """
                #version 330
                flat in vec2 value;
                void main() {}
                """);
    }

    private static void expect(IrisFlywheelStageInterfaceValidator.Failure expected,
                               String vertex, String fragment) {
        var result = IrisFlywheelStageInterfaceValidator.inspect(vertex, fragment);
        require(!result.accepted() && result.failure() == expected,
                "expected " + expected + " but got " + result.failure() + ": " + result.detail());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
