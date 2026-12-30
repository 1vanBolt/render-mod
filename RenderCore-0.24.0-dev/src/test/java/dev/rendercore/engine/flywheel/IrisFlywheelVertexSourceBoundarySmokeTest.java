package dev.rendercore.engine.flywheel;

/** Verifies the legacy-source boundary rejects unsafe transform states. */
public final class IrisFlywheelVertexSourceBoundarySmokeTest {
    private IrisFlywheelVertexSourceBoundarySmokeTest() {
    }

    public static void main(String[] args) {
        var valid = IrisFlywheelVertexSourceBoundary.inspect("""
                #version 400 compatibility
                // iris_ColorModulator and gl_Color in comments are not executable references.
                void main() { gl_Position = gl_Vertex; }
                """);
        require(valid.accepted(), "legacy JCPP-expanded source should pass the boundary");

        var transformed = IrisFlywheelVertexSourceBoundary.inspect("""
                #version 400
                in vec2 iris_UV0;
                void main() { gl_Position = vec4(iris_UV0, 0.0, 1.0); }
                """);
        require(!transformed.accepted(), "already transformed Iris source must be rejected");
        require(transformed.failure()
                        == IrisFlywheelVertexSourceBoundary.Failure.ALREADY_IRIS_TRANSFORMED,
                "transformed source should report the typed stage failure");
        require("iris_UV0".equals(transformed.identifier()),
                "diagnostic should identify the transformed token");

        var color = IrisFlywheelVertexSourceBoundary.inspect("""
                #version 400
                void main() { vec4 c = gl_Color; gl_Position = gl_Vertex + c; }
                """);
        require(!color.accepted(), "gl_Color must be rejected until ColorModulator is preserved");
        require(color.failure()
                        == IrisFlywheelVertexSourceBoundary.Failure.COLOR_MODULATION_UNSUPPORTED,
                "color source should report unsupported modulation");

        var empty = IrisFlywheelVertexSourceBoundary.inspect(" // only comment");
        require(!empty.accepted(), "comment-only source must be rejected as empty executable source");
        require(empty.failure() == IrisFlywheelVertexSourceBoundary.Failure.EMPTY_SOURCE,
                "comment-only source should report empty source");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
