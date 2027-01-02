package dev.rendercore.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rendercore.engine.flywheel.FlywheelIrisSamplerReservationHook;
import net.irisshaders.iris.gl.sampler.SamplerLimits;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import java.util.Set;

/**
 * Reserves Flywheel's fixed vertex-sampler units only for a shader created
 * inside RenderCore's positively identified synchronous factory scope.
 */
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.ExtendedShader", remap = false)
public abstract class IrisExtendedShaderSamplerReservationMixin {
    @ModifyArgs(
            method = "<init>(Lnet/minecraft/server/packs/resources/ResourceProvider;Ljava/lang/String;"
                    + "Lcom/mojang/blaze3d/vertex/VertexFormat;Z"
                    + "Lnet/irisshaders/iris/gl/framebuffer/GlFramebuffer;"
                    + "Lnet/irisshaders/iris/gl/framebuffer/GlFramebuffer;"
                    + "Lnet/irisshaders/iris/gl/blending/BlendModeOverride;"
                    + "Lnet/irisshaders/iris/gl/blending/AlphaTest;"
                    + "Ljava/util/function/Consumer;Ljava/util/function/BiConsumer;Z"
                    + "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;"
                    + "Ljava/util/List;Lnet/irisshaders/iris/uniforms/custom/CustomUniforms;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/irisshaders/iris/gl/program/ProgramSamplers;builder"
                            + "(ILjava/util/Set;)Lnet/irisshaders/iris/gl/program/ProgramSamplers$Builder;"),
            remap = false)
    private void rendercore$reserveFlywheelVertexSamplers(
            Args args,
            @Local(argsOnly = true) String constructorShaderName) {
        // ProgramSamplers.builder's first argument is the GL program handle, not a texture-unit limit.
        // Read Iris' own cached fragment-stage limit, which is the allocator limit used by its Builder.
        int maxTextureUnits = SamplerLimits.get().getMaxTextureUnits();
        @SuppressWarnings("unchecked")
        Set<Integer> irisReservedUnits = (Set<Integer>) args.get(1);
        args.set(1, FlywheelIrisSamplerReservationHook.reservedUnits(
                constructorShaderName, maxTextureUnits, irisReservedUnits));
    }
}
