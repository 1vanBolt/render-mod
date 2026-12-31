package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.FlywheelIrisPooledMeshAccess;

import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps MeshPool's native upload allocation in lockstep with the 52-byte view.
 */
@Mixin(value = MeshPool.PooledMesh.class, remap = false)
public abstract class FlywheelPooledMeshMixin implements FlywheelIrisPooledMeshAccess {
    @Unique private boolean rendercore$extendedStride;

    @Override
    public void rendercore$setExtendedStride(boolean extended) {
        rendercore$extendedStride = extended;
    }

    @Override
    public boolean rendercore$usesExtendedStride() {
        return rendercore$extendedStride;
    }
    @Shadow public abstract int vertexCount();

    @Inject(method = "byteSize()I", at = @At("HEAD"), cancellable = true, remap = false)
    private void rendercore$useExtendedAllocationSize(CallbackInfoReturnable<Integer> cir) {
        if (rendercore$extendedStride) {
            cir.setReturnValue(Math.multiplyExact(
                    FlywheelIrisVertexLayout.EXT_STRIDE, vertexCount()));
        }
    }
}
