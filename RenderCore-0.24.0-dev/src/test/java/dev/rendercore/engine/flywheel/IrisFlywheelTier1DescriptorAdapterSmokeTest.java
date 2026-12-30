package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.material.LightShaders;
import dev.engine_room.flywheel.lib.material.StandardMaterialShaders;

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
