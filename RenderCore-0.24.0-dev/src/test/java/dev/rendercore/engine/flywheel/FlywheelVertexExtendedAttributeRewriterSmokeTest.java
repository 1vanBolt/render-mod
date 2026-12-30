package dev.rendercore.engine.flywheel;

/** Smoke test for AST rewriting of Iris extended terrain attributes. */
public final class FlywheelVertexExtendedAttributeRewriterSmokeTest {
    private FlywheelVertexExtendedAttributeRewriterSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                #version 400 compatibility
                in vec4 at_tangent;
                in vec3 at_midBlock;
                in vec2 mc_Entity;
                in vec2 mc_midTexCoord;
                void main() {
                    vec3 tangent = at_tangent.xyz;
                    float handedness = at_tangent.w;
                    float midBlockZ = at_midBlock.z;
                    vec2 entity = mc_Entity;
                    vec2 midUv = mc_midTexCoord;
                    gl_Position = vec4(tangent + midBlockZ + entity.x + midUv.x + handedness);
                }
                """;

        FlywheelVertexExtendedAttributeRewriter.Result result =
                FlywheelVertexExtendedAttributeRewriter.rewrite(source);
        String rewritten = result.source();

        require(!rewritten.contains("in vec4 at_tangent"), "at_tangent declaration remains");
        require(!rewritten.contains("in vec3 at_midBlock"), "at_midBlock declaration remains");
        require(!rewritten.contains("in vec2 mc_Entity"), "mc_Entity declaration remains");
        require(!rewritten.contains("in vec2 mc_midTexCoord"), "mc_midTexCoord declaration remains");

        require(rewritten.contains("_flw_at_tangent.xyz"), "existing tangent swizzle was not preserved");
        require(rewritten.contains("_flw_at_tangent.w"), "existing tangent component was not preserved");
        require(rewritten.contains("_flw_at_midBlock.z"), "midBlock swizzle was not preserved");
        require(rewritten.contains("_flw_v_mc_Entity.xy"), "mc_Entity was not padded/mapped");
        require(rewritten.contains("_flw_mc_midTexCoord.xy"), "midTexCoord was not mapped");

        require(result.originalDimensions().get("at_tangent") == 4, "tangent dimension not captured");
        require(result.originalDimensions().get("at_midBlock") == 3, "midBlock dimension not captured");
        require(result.originalDimensions().get("mc_Entity") == 2, "mc_Entity dimension not captured");
        require(result.originalDimensions().get("mc_midTexCoord") == 2, "midTexCoord dimension not captured");

        String narrow = """
                #version 400 compatibility
                in float at_midBlock;
                in vec3 mc_Entity;
                void main() {
                    float x = at_midBlock;
                    vec3 entity = mc_Entity;
                    gl_Position = vec4(x + entity.x);
                }
                """;
        FlywheelVertexExtendedAttributeRewriter.Result narrowRewrite =
                FlywheelVertexExtendedAttributeRewriter.rewrite(narrow);
        String narrowResult = narrowRewrite.source();
        require(narrowResult.contains("_flw_at_midBlock.x"), "scalar attribute was not narrowed");
        require(narrowRewrite.originalDimensions().get("mc_Entity") == 3,
                "three-component mc_Entity dimension was not captured");
        require(narrowResult.contains("vec3") && narrowResult.contains("_flw_v_mc_Entity.xy")
                        && narrowResult.contains("0.0"),
                "three-component mc_Entity was not padded");

        expectFailure(() -> FlywheelVertexExtendedAttributeRewriter.rewrite("void main() {}"),
                "missing version must fail closed");
        expectFailure(() -> FlywheelVertexExtendedAttributeRewriter.rewrite("""
                #version 400 compatibility
                in mat4 at_tangent;
                void main() { gl_Position = vec4(0.0); }
                """), "matrix extended attributes must fail closed");
        expectFailure(() -> FlywheelVertexExtendedAttributeRewriter.rewrite("""
                #version 400 compatibility
                in vec4 at_tangent;
                in vec3 at_tangent;
                void main() { gl_Position = vec4(0.0); }
                """), "duplicate extended attribute declarations must fail closed");
        expectFailure(() -> FlywheelVertexExtendedAttributeRewriter.rewrite("""
                #version 400 compatibility
                in vec4 at_tangent, unrelatedAttribute;
                void main() { gl_Position = vec4(0.0); }
                """), "mixed extended/unrelated declarations must fail closed");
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
