package dev.rendercore.mixin;

import com.google.common.collect.ImmutableSet;
import dev.rendercore.engine.flywheel.IrisFlywheelSamplerReservations;
import net.irisshaders.iris.gl.program.ProgramSamplers;
import net.irisshaders.iris.gl.sampler.SamplerHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Registers Flywheel's material sampler aliases and externally-bound texture-buffer
 * uniforms before Iris finalizes ProgramSamplers. Iris owns T0-T2 texture bindings;
 * Flywheel owns the T4-T6 texture-buffer bindings.
 */
@Mixin(targets = "net.irisshaders.iris.gl.program.ProgramSamplers$Builder", remap = false)
public abstract class IrisProgramSamplersBuilderMixin {
    @Shadow @Final private int program;
    @Shadow @Final private ImmutableSet<Integer> reservedTextureUnits;

    @Inject(
            method = "build()Lnet/irisshaders/iris/gl/program/ProgramSamplers;",
            at = @At("HEAD"),
            remap = false
    )
    private void rendercore$registerFlywheelExternalSamplers(
            CallbackInfoReturnable<ProgramSamplers> cir) {
        IrisFlywheelSamplerReservations.registerExternalSamplers(
                program, reservedTextureUnits, (SamplerHolder) (Object) this);
    }
}
