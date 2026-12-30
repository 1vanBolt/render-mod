package dev.rendercore.engine.flywheel;

/** Smoke test for context-dependent legacy Flywheel/Iris vertex built-ins. */
public final class FlywheelVertexContextualBuiltinRewriterSmokeTest {
    private FlywheelVertexContextualBuiltinRewriterSmokeTest() {
    }

    public static void main(String[] args) {
        String source = """
                #version 400 compatibility
                #extension GL_ARB_explicit_attrib_location : enable
                #extension GL_ARB_shader_bit_encoding : enable
                void main() {
                    gl_Position = ftransform() + gl_Vertex;
                    vec4 lightUv = gl_MultiTexCoord1;
                    vec4 color = gl_Color;
                }
                """;

        String world = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                source, false, true);
        require(!world.contains("ftransform()"), "ftransform was not rewritten");
        require(world.contains("flw_viewProjection") && world.contains("flw_vertexPos"),
                "ftransform replacement is missing");
        require(!world.contains("gl_MultiTexCoord1"), "world light UV input was not rewritten");
        require(world.contains("flw_vertexLight") && world.contains("256.0"),
                "world light UV mapping is missing");
        require(world.contains("gl_Color"),
                "legacy color must be preserved for Iris ColorModulator transformation");
        require(world.contains("rendercore_flywheel_light_lut_enabled"),
                "light-LUT mode marker is missing");
        int versionDirective = world.indexOf("#version");
        int firstExtensionDirective = world.indexOf("#extension GL_ARB_explicit_attrib_location : enable");
        int lastExtensionDirective = world.indexOf("#extension GL_ARB_shader_bit_encoding : enable");
        int markerDeclaration = world.indexOf("const int rendercore_flywheel_light_lut_enabled = 1;");
        int shaderToken = world.indexOf("void main()");
        require(versionDirective < firstExtensionDirective && firstExtensionDirective < lastExtensionDirective
                        && lastExtensionDirective < markerDeclaration && markerDeclaration < shaderToken,
                "light-LUT marker declaration must follow every #extension directive and precede shader code");
        require(IrisFlywheelPostTransformColorAdapter.hasIdentifier(
                        world, "rendercore_flywheel_light_lut_enabled"),
                "light-LUT marker declaration must be detectable by the post-transform bridge");
        require(!IrisFlywheelPostTransformColorAdapter.hasIdentifier(
                        "// rendercore_flywheel_light_lut_enabled\nvoid main() {}",
                        "rendercore_flywheel_light_lut_enabled"),
                "comment-only marker text must not enable light-LUT AO modulation");

        String shadow = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                source, true, true);
        require(!shadow.contains("ftransform()"), "shadow ftransform was not rewritten");
        require(shadow.contains("gl_MultiTexCoord1"),
                "shadow path must preserve gl_MultiTexCoord1");
        require(!shadow.contains("rendercore_flywheel_light_lut_enabled"),
                "shadow path must not enable world light-LUT AO modulation");
        require(shadow.contains("gl_Color"),
                "shadow legacy color must be preserved for Iris ColorModulator transformation");

        String noLightLut = FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins(
                source, false, false);
        require(noLightLut.contains("gl_Color"),
                "plain legacy color must be preserved for Iris ColorModulator transformation");
        require(!noLightLut.contains("rendercore_flywheel_light_lut_enabled"),
                "light-LUT marker must be absent when light LUT is disabled");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
