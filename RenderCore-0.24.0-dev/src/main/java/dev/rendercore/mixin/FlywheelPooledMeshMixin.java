package dev.rendercore.mixin;

import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps MeshPool's native upload allocation in lockstep with the 52-byte view.
 */
@Mixin(value = MeshPool.PooledMesh.class, remap = false)
public abstract class FlywheelPooledMeshMixin {
    @Shadow public abstract int vertexCount();

    @Inject(method = "byteSize()I", at = @At("HEAD"), cancellable = true, remap = false)
    private void rendercore$useExtendedAllocationSize(CallbackInfoReturnable<Integer> cir) {
        if (FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive()) {
            cir.setReturnValue(Math.multiplyExact(
                    FlywheelIrisVertexLayout.EXT_STRIDE, vertexCount()));
        }
    }
}
