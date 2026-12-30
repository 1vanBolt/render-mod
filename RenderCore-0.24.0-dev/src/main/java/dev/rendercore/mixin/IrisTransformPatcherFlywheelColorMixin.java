package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.IrisFlywheelPostTransformColorAdapter;
import dev.rendercore.engine.flywheel.IrisFlywheelPostTransformColorAdapter.Result;
import dev.rendercore.engine.flywheel.IrisFlywheelStageInterfaceValidator;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Rebinds Iris' transformed iris_Color input after every Iris AST patch has
 * completed, preserving the ColorModulator expression and EntityPatcher's
 * raw iris_vertexColor passthrough.
 */
@Mixin(targets = "net.irisshaders.iris.pipeline.transform.TransformPatcher", remap = false)
public abstract class IrisTransformPatcherFlywheelColorMixin {
    @Inject(
            method = "transformInternal(Ljava/lang/String;Ljava/util/Map;Lnet/irisshaders/iris/pipeline/transform/parameter/Parameters;)Ljava/util/Map;",
            at = @At("RETURN"),
            remap = false
    )
    private static void rendercore$adaptFlywheelVertexColor(
            String name,
            Map<PatchShaderType, String> inputs,
            Parameters parameters,
            CallbackInfoReturnable<Map<PatchShaderType, String>> cir) {
        if (parameters == null || parameters.patch != Patch.VANILLA || inputs == null) return;

        String originalVertex = inputs.get(PatchShaderType.VERTEX);
        if (!IrisFlywheelPostTransformColorAdapter.hasFlywheelVertexAbi(originalVertex)) return;

        Map<PatchShaderType, String> transformed = cir.getReturnValue();
        if (transformed == null) {
            throw new IllegalStateException("Iris returned no transformed stages for a Flywheel vertex program");
        }
        String transformedVertex = transformed.get(PatchShaderType.VERTEX);
        if (transformedVertex == null) {
            throw new IllegalStateException("Iris omitted the transformed vertex stage for a Flywheel program");
        }

        boolean useLightLut = IrisFlywheelPostTransformColorAdapter.hasIdentifier(
                originalVertex, "rendercore_flywheel_light_lut_enabled");
        Result adapted = IrisFlywheelPostTransformColorAdapter.adapt(transformedVertex, useLightLut);
        if (!adapted.accepted()) {
            throw new IllegalStateException("Iris/Flywheel ColorModulator bridge rejected "
                    + adapted.failure() + ": " + adapted.detail());
        }

        if (transformed.containsKey(PatchShaderType.GEOMETRY)
                || transformed.containsKey(PatchShaderType.TESS_CONTROL)
                || transformed.containsKey(PatchShaderType.TESS_EVAL)
                || transformed.containsKey(PatchShaderType.COMPUTE)) {
            throw new IllegalStateException("Iris/Flywheel Tier 1 does not support geometry, tessellation or compute stages");
        }
        String transformedFragment = transformed.get(PatchShaderType.FRAGMENT);
        IrisFlywheelStageInterfaceValidator.Result interfaceResult =
                IrisFlywheelStageInterfaceValidator.inspect(adapted.source(), transformedFragment);
        if (!interfaceResult.accepted()) {
            throw new IllegalStateException("Iris/Flywheel final stage interface rejected "
                    + interfaceResult.failure() + " for " + interfaceResult.varying()
                    + ": " + interfaceResult.detail());
        }

        EnumMap<PatchShaderType, String> updated = new EnumMap<>(PatchShaderType.class);
        updated.putAll(transformed);
        updated.put(PatchShaderType.VERTEX, adapted.source());
        cir.setReturnValue(updated);
    }
}
