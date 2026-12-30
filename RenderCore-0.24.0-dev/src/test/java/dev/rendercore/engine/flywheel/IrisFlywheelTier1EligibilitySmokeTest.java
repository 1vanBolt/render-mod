package dev.rendercore.engine.flywheel;

import java.util.EnumSet;

/** Pure positive/negative fixtures for the two-stage Tier 1 policy. */
public final class IrisFlywheelTier1EligibilitySmokeTest {
    private IrisFlywheelTier1EligibilitySmokeTest() {
    }

    public static void main(String[] args) {
        var program = IrisFlywheelTier1Eligibility.inspectProgram(programDescriptor());
        require(program.eligible(), "attested default world program should be a Tier 1 candidate");

        var unsupportedProgram = IrisFlywheelTier1Eligibility.inspectProgram(
                new IrisFlywheelTier1Eligibility.ProgramDescriptor(
                        "flywheel:instance/transformed.vert", "EMBEDDED",
                        "flywheel:light/smooth_when_embedded.glsl",
                        "flywheel:material/default.vert", "flywheel:material/default.frag",
                        false, false, "OFF", IrisFlywheelTier1SourceAttestorSmokeTest.attestedTransformed()));
        require(unsupportedProgram.failures().contains(
                        IrisFlywheelTier1Eligibility.ProgramFailure.UNSUPPORTED_CONTEXT),
                "embedded context must be rejected");
        require(!IrisFlywheelTier1Eligibility.inspectProgram(null).eligible(),
                "null program descriptor must fail closed");

        var mismatchedAttestation = IrisFlywheelTier1Eligibility.inspectProgram(
                new IrisFlywheelTier1Eligibility.ProgramDescriptor(
                        "flywheel:instance/posed.vert", "DEFAULT",
                        "flywheel:light/smooth_when_embedded.glsl",
                        "flywheel:material/default.vert", "flywheel:material/default.frag",
                        false, false, "OFF", IrisFlywheelTier1SourceAttestorSmokeTest.attestedTransformed()));
        require(mismatchedAttestation.failures().contains(
                        IrisFlywheelTier1Eligibility.ProgramFailure.INSTANCE_LAYOUT_NOT_ATTESTED),
                "attestation for transformed layout must not authorize posed instance layout");

        var neutral = IrisFlywheelTier1Eligibility.inspectMaterial(program, materialDescriptor(true, true));
        require(neutral.eligible(), "fully bridged neutral material should be eligible");

        var unbridged = IrisFlywheelTier1Eligibility.inspectMaterial(program, materialDescriptor(false, false));
        require(unbridged.failures().contains(
                        IrisFlywheelTier1Eligibility.MaterialFailure.DIFFUSE_TEXTURE_BRIDGE_MISSING),
                "diffuse sampler without bridge must be rejected");
        require(unbridged.failures().contains(
                        IrisFlywheelTier1Eligibility.MaterialFailure.SHADERPACK_OUTPUT_BRIDGE_MISSING),
                "shaderpack output without bridge must be rejected");

        var changedFog = materialDescriptor(true, true);
        changedFog = new IrisFlywheelTier1Eligibility.MaterialDescriptor(
                changedFog.materialVertexShader(), changedFog.materialFragmentShader(),
                "flywheel:fog/linear.glsl", changedFog.cutoutShader(), changedFog.lightShader(),
                changedFog.blockAtlasTexture(), changedFog.diffuseTextureBridgeReady(),
                changedFog.shaderpackOutputBridgeReady(), changedFog.blur(), changedFog.mipmap(),
                changedFog.backfaceCulling(), changedFog.polygonOffset(), changedFog.depthTest(),
                changedFog.transparency(), changedFog.writeMask(), changedFog.useOverlay(),
                changedFog.useLight(), changedFog.cardinalLightingMode(), changedFog.ambientOcclusion());
        require(IrisFlywheelTier1Eligibility.inspectMaterial(program, changedFog).failures()
                        .contains(IrisFlywheelTier1Eligibility.MaterialFailure.FOG_NOT_NEUTRAL),
                "draw-time fog must be checked independently of the cached program key");

        var changedMaterial = materialDescriptor(true, true);
        changedMaterial = new IrisFlywheelTier1Eligibility.MaterialDescriptor(
                changedMaterial.materialVertexShader(), changedMaterial.materialFragmentShader(),
                changedMaterial.fogShader(), changedMaterial.cutoutShader(), changedMaterial.lightShader(),
                changedMaterial.blockAtlasTexture(), changedMaterial.diffuseTextureBridgeReady(),
                changedMaterial.shaderpackOutputBridgeReady(), changedMaterial.blur(), changedMaterial.mipmap(),
                changedMaterial.backfaceCulling(), changedMaterial.polygonOffset(), changedMaterial.depthTest(),
                "TRANSLUCENT", changedMaterial.writeMask(), changedMaterial.useOverlay(),
                changedMaterial.useLight(), changedMaterial.cardinalLightingMode(), changedMaterial.ambientOcclusion());
        require(IrisFlywheelTier1Eligibility.inspectMaterial(program, changedMaterial).failures()
                        .contains(IrisFlywheelTier1Eligibility.MaterialFailure.TRANSPARENCY_UNSUPPORTED),
                "per-draw transparency changes must be rejected");

        var deniedProgram = IrisFlywheelTier1Eligibility.inspectProgram(
                new IrisFlywheelTier1Eligibility.ProgramDescriptor(
                        "flywheel:instance/transformed.vert", "DEFAULT",
                        "flywheel:light/smooth_when_embedded.glsl",
                        "flywheel:material/default.vert", "flywheel:material/default.frag",
                        true, true, "EVALUATE", null));
        require(EnumSet.allOf(IrisFlywheelTier1Eligibility.ProgramFailure.class)
                        .containsAll(deniedProgram.failures()),
                "program-level unsafe flags should produce typed rejection reasons");
        require(!IrisFlywheelTier1Eligibility.inspectMaterial(deniedProgram, materialDescriptor(true, true))
                        .eligible(),
                "material must never pass when its cached program is ineligible");
    }

    private static IrisFlywheelTier1Eligibility.ProgramDescriptor programDescriptor() {
        return new IrisFlywheelTier1Eligibility.ProgramDescriptor(
                "flywheel:instance/transformed.vert", "DEFAULT",
                "flywheel:light/smooth_when_embedded.glsl",
                "flywheel:material/default.vert", "flywheel:material/default.frag",
                false, false, "OFF", IrisFlywheelTier1SourceAttestorSmokeTest.attestedTransformed());
    }

    private static IrisFlywheelTier1Eligibility.MaterialDescriptor materialDescriptor(
            boolean diffuseBridge, boolean outputBridge) {
        return new IrisFlywheelTier1Eligibility.MaterialDescriptor(
                "flywheel:material/default.vert", "flywheel:material/default.frag",
                "flywheel:fog/none.glsl", "flywheel:cutout/off.glsl",
                "flywheel:light/smooth_when_embedded.glsl",
                true, diffuseBridge, outputBridge,
                false, true, true, false,
                "LEQUAL", "OPAQUE", "COLOR_DEPTH",
                false, false, "OFF", false);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
