package dev.rendercore.engine.flywheel;

import java.util.LinkedHashMap;
import java.util.Map;

/** Verifies source overrides and instance-layout drift fail closed. */
public final class IrisFlywheelTier1SourceAttestorSmokeTest {
    private IrisFlywheelTier1SourceAttestorSmokeTest() {
    }

    public static void main(String[] args) {
        Map<String, String> sources = commonSources();
        sources.put("flywheel:instance/transformed.vert", transformedSource());
        var valid = IrisFlywheelTier1SourceAttestor.inspect(sources,
                "flywheel:instance/transformed.vert",
                "size=76;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0");
        require(valid.verified(), "exact release source and instance layout should attest");
        require(valid.verifiedResources().size() == 6,
                "all five common resources and selected instance source should be verified");
        require("flywheel:instance/transformed.vert".equals(valid.instanceVertexShader()),
                "attestation must be bound to the exact instance vertex shader");

        Map<String, String> posedSources = commonSources();
        posedSources.put("flywheel:instance/posed.vert", posedSource());
        var posed = IrisFlywheelTier1SourceAttestor.inspect(posedSources,
                "flywheel:instance/posed.vert",
                "size=112;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0"
                        + "|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0|normal:float_mat3@76+36/0");
        require(posed.verified(), "posed instance release source and byte layout should attest");

        Map<String, String> orientedSources = commonSources();
        orientedSources.put("flywheel:instance/oriented.vert", orientedSource());
        var oriented = IrisFlywheelTier1SourceAttestor.inspect(orientedSources,
                "flywheel:instance/oriented.vert",
                "size=52;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0"
                        + "|light:ushort[2]@8+4/0|position:float[3]@12+12/0"
                        + "|pivot:float[3]@24+12/0|rotation:float[4]@36+16/0");
        require(oriented.verified(), "oriented instance release source and byte layout should attest");

        Map<String, String> altered = commonSources();
        altered.put("flywheel:instance/transformed.vert", transformedSource());
        altered.put("flywheel:material/default.frag",
                "void flw_materialFragment() { flw_fragColor = vec4(1.0); }\n");
        var overridden = IrisFlywheelTier1SourceAttestor.inspect(altered,
                "flywheel:instance/transformed.vert",
                "size=76;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0");
        require(overridden.failures().contains(IrisFlywheelTier1SourceAttestor.Failure.SOURCE_HASH_MISMATCH),
                "resource-pack override must fail the source fingerprint check");

        Map<String, String> missing = commonSources();
        missing.put("flywheel:instance/transformed.vert", transformedSource());
        missing.remove("flywheel:fog/none.glsl");
        var missingResult = IrisFlywheelTier1SourceAttestor.inspect(missing,
                "flywheel:instance/transformed.vert",
                "size=76;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0");
        require(missingResult.failures().contains(IrisFlywheelTier1SourceAttestor.Failure.MISSING_SOURCE),
                "missing neutral fog source must fail attestation");

        var wrongLayout = IrisFlywheelTier1SourceAttestor.inspect(sources,
                "flywheel:instance/transformed.vert",
                "color:ubyte[4]|overlay:short[2]|light:ushort[2]|pose:float_mat4");
        require(wrongLayout.failures().contains(IrisFlywheelTier1SourceAttestor.Failure.INSTANCE_LAYOUT_MISMATCH),
                "layout signature drift must fail attestation");

        var unknown = IrisFlywheelTier1SourceAttestor.inspect(sources,
                "flywheel:instance/shadow.vert", "unknown");
        require(unknown.failures().contains(IrisFlywheelTier1SourceAttestor.Failure.UNSUPPORTED_INSTANCE_SHADER),
                "shadow/unknown instance shader must fail attestation");

        require(IrisFlywheelTier1SourceAttestor.sha256("a\r\nb\r\n")
                        .equals(IrisFlywheelTier1SourceAttestor.sha256("a\nb\n")),
                "CRLF normalization must be deterministic");
    }

    static IrisFlywheelTier1SourceAttestor.Result attestedTransformed() {
        Map<String, String> sources = commonSources();
        sources.put("flywheel:instance/transformed.vert", transformedSource());
        return IrisFlywheelTier1SourceAttestor.inspect(sources,
                "flywheel:instance/transformed.vert",
                "size=76;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0");
    }

    static Map<String, String> commonSources() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("flywheel:material/default.vert", "void flw_materialVertex() {\n}\n");
        sources.put("flywheel:material/default.frag", "void flw_materialFragment() {\n}\n");
        sources.put("flywheel:light/smooth_when_embedded.glsl", """
                void flw_shaderLight() {
                    #ifdef FLW_EMBEDDED
                    FlwLightAo light;
                    if (flw_light(flw_vertexPos.xyz, flw_vertexNormal, light)) {
                        flw_fragLight = max(flw_fragLight, light.light);

                        if (flw_material.ambientOcclusion) {
                            flw_fragColor.rgb *= light.ao;
                        }
                    }
                    #endif
                }
                """);
        sources.put("flywheel:fog/none.glsl", "vec4 flw_fogFilter(vec4 color) {\n    return color;\n}\n");
        sources.put("flywheel:cutout/off.glsl", "bool flw_discardPredicate(vec4 color) {\n    return false;\n}\n");
        return sources;
    }

    static String posedSource() {
        return """
                void flw_instanceVertex(in FlwInstance i) {
                    flw_vertexPos = i.pose * flw_vertexPos;
                    flw_vertexNormal = i.normal * flw_vertexNormal;
                    flw_vertexColor *= i.color;
                    flw_vertexOverlay = i.overlay;
                    // Some drivers have a bug where uint over float division is invalid, so use an explicit cast.
                    flw_vertexLight = max(vec2(i.light) / 256.0, flw_vertexLight);
                }
                """;
    }

    static String orientedSource() {
        return """
                #include "flywheel:util/quaternion.glsl"

                void flw_instanceVertex(in FlwInstance i) {
                    flw_vertexPos = vec4(rotateByQuaternion(flw_vertexPos.xyz - i.pivot, i.rotation) + i.pivot + i.position, 1.0);
                    flw_vertexNormal = rotateByQuaternion(flw_vertexNormal, i.rotation);
                    flw_vertexColor *= i.color;
                    flw_vertexOverlay = i.overlay;
                    // Some drivers have a bug where uint over float division is invalid, so use an explicit cast.
                    flw_vertexLight = max(vec2(i.light) / 256.0, flw_vertexLight);
                }
                """;
    }

    static String transformedSource() {
        return """
                void flw_instanceVertex(in FlwInstance i) {
                    flw_vertexPos = i.pose * flw_vertexPos;
                    flw_vertexNormal = mat3(transpose(inverse(i.pose))) * flw_vertexNormal;
                    flw_vertexColor *= i.color;
                    flw_vertexOverlay = i.overlay;
                    // Some drivers have a bug where uint over float division is invalid, so use an explicit cast.
                    flw_vertexLight = max(vec2(i.light) / 256.0, flw_vertexLight);
                }
                """;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
