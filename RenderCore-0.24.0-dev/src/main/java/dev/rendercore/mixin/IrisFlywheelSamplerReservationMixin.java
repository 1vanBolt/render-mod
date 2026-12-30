package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.IrisFlywheelSamplerReservations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import java.util.Set;

/**
 * Adds only the active Flywheel texture-buffer units to Iris' reserved set
 * before ProgramSamplers allocates any shaderpack samplers.
 */
@Mixin(targets = "net.irisshaders.iris.pipeline.programs.ExtendedShader", remap = false)
public abstract class IrisFlywheelSamplerReservationMixin {
    @ModifyArgs(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/irisshaders/iris/gl/program/ProgramSamplers;builder(ILjava/util/Set;)Lnet/irisshaders/iris/gl/program/ProgramSamplers$Builder;"
            ),
            remap = false
    )
    private void rendercore$reserveActiveFlywheelUnits(Args args) {
        int program = args.get(0);
        @SuppressWarnings("unchecked")
        Set<Integer> reservedUnits = (Set<Integer>) args.get(1);

        IrisFlywheelSamplerReservations.Plan plan =
                IrisFlywheelSamplerReservations.inspect(program, reservedUnits);
        if (plan.rejected()) {
            throw new IllegalStateException(plan.failure());
        }
        args.set(1, plan.reservedUnits());
    }
}
