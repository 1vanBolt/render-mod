package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.lib.material.FogShaders;
import dev.engine_room.flywheel.lib.material.LightShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.material.StandardMaterialShaders;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.api.material.WriteMask;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.Map;

/** Verifies the adapter extracts the actual Flywheel program/material API contract. */
public final class IrisFlywheelTier1DescriptorAdapterSmokeTest {
    private IrisFlywheelTier1DescriptorAdapterSmokeTest() {
    }

    public static void main(String[] args) {
        var transformed = InstanceTypes.TRANSFORMED.layout();
        String signature = IrisFlywheelTier1DescriptorAdapter.layoutSignature(transformed);
        require(signature.equals("size=76;align=4;color:normalized_ubyte[4]@0+4/0"
                        + "|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0"),
                "actual transformed layout signature must match release layout: " + signature);

        var posed = InstanceTypes.POSED.layout();
        require(IrisFlywheelTier1DescriptorAdapter.layoutSignature(posed).contains(
                        "normal:float_mat3@76+36/0"),
                "posed layout signature must attest the normal matrix tail");

        var oriented = InstanceTypes.ORIENTED.layout();
        require(IrisFlywheelTier1DescriptorAdapter.layoutSignature(oriented).equals(
                "size=52;align=4;color:normalized_ubyte[4]@0+4/0"
                        + "|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0"
                        + "|position:float[3]@12+12/0|pivot:float[3]@24+12/0"
                        + "|rotation:float[4]@36+16/0"),
                "oriented layout signature must match release layout");

        Map<String, String> sources = IrisFlywheelTier1SourceAttestorSmokeTest.commonSources();
        sources.put("flywheel:instance/transformed.vert",
                IrisFlywheelTier1SourceAttestorSmokeTest.transformedSource());
        var key = new PipelineCompiler.PipelineProgramKey(
                InstanceTypes.TRANSFORMED,
                ContextShader.DEFAULT,
                LightShaders.SMOOTH_WHEN_EMBEDDED,
                StandardMaterialShaders.DEFAULT,
                false,
                false,
                PipelineCompiler.OitMode.OFF);
        var descriptor = IrisFlywheelTier1DescriptorAdapter.program(key, sources);
        var program = IrisFlywheelTier1Eligibility.inspectProgram(descriptor);
        require(program.eligible(), "actual default transformed program key should pass source attestation");

        var neutralMaterial = SimpleMaterial.builder()
                .fog(FogShaders.NONE)
                .cutout(CutoutShaders.OFF)
                .light(LightShaders.SMOOTH_WHEN_EMBEDDED)
                .texture(InventoryMenu.BLOCK_ATLAS)
                .blur(false)
                .mipmap(true)
                .backfaceCulling(true)
                .polygonOffset(false)
                .depthTest(DepthTest.LEQUAL)
                .transparency(Transparency.OPAQUE)
                .writeMask(WriteMask.COLOR_DEPTH)
                .useOverlay(false)
                .useLight(false)
                .cardinalLightingMode(CardinalLightingMode.OFF)
                .ambientOcclusion(false)
                .build();
        var materialDescriptor = IrisFlywheelTier1DescriptorAdapter.material(neutralMaterial);
        var unbridged = IrisFlywheelTier1Eligibility.inspectMaterial(program, materialDescriptor);
        require(unbridged.failures().contains(
                        IrisFlywheelTier1Eligibility.MaterialFailure.DIFFUSE_TEXTURE_BRIDGE_MISSING)
                        && unbridged.failures().contains(
                        IrisFlywheelTier1Eligibility.MaterialFailure.SHADERPACK_OUTPUT_BRIDGE_MISSING),
                "adapter must default both unimplemented bridge capabilities to unavailable");

        var bridged = IrisFlywheelTier1Eligibility.inspectMaterial(program,
                IrisFlywheelTier1DescriptorAdapter.material(neutralMaterial,
                        new IrisFlywheelTier1DescriptorAdapter.BridgeCapabilities(true, true)));
        require(bridged.eligible(), "neutral material should pass only when both bridge capabilities are explicit");

        try {
            IrisFlywheelTier1DescriptorAdapter.layoutSignature(null);
            throw new AssertionError("null layout must fail closed");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
