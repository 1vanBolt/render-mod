package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.FlywheelIrisMeshAbiGate;
import dev.rendercore.engine.flywheel.FlywheelIrisMeshPoolAccess;
import dev.rendercore.engine.flywheel.FlywheelIrisPooledMeshAccess;
import dev.engine_room.flywheel.api.model.Mesh;

import dev.engine_room.flywheel.backend.engine.IndexPool;
import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;
import dev.engine_room.flywheel.lib.vertex.VertexView;
import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexLayout;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Switches MeshPool's upload view and VBO attribute binding as one gated unit.
 */
@Mixin(value = MeshPool.class, remap = false)
public abstract class FlywheelMeshPoolMixin implements FlywheelIrisMeshPoolAccess {
    @Unique private boolean rendercore$extendedVertexViewInstalled;

    @Override
    public boolean rendercore$hasExtendedVertexView() {
        return rendercore$extendedVertexViewInstalled;
    }
    @Shadow @Final @Mutable private VertexView vertexView;
    @Shadow @Final private GlBuffer vbo;
    @Shadow @Final private IndexPool indexPool;

    @Inject(method = "<init>()V", at = @At("TAIL"), remap = false)
    private void rendercore$installExtendedUploadView(CallbackInfo ci) {
        rendercore$extendedVertexViewInstalled = rendercore$extendedPathActive();
        if (rendercore$extendedVertexViewInstalled) {
            vertexView = FlywheelIrisVertexLayout.createVertexView();
        }
    }

    @Inject(method = "alloc(Ldev/engine_room/flywheel/api/model/Mesh;)Ldev/engine_room/flywheel/backend/engine/MeshPool$PooledMesh;",
            at = @At("RETURN"), remap = false)
    private void rendercore$markPooledMeshStride(Mesh mesh,
            CallbackInfoReturnable<MeshPool.PooledMesh> cir) {
        if (cir.getReturnValue() instanceof FlywheelIrisPooledMeshAccess access) {
            access.rendercore$setExtendedStride(rendercore$extendedVertexViewInstalled);
        }
    }

    @Inject(method = "bind(Ldev/engine_room/flywheel/backend/gl/array/GlVertexArray;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void rendercore$bindExtendedVertexLayout(GlVertexArray vertexArray, CallbackInfo ci) {
        if (!rendercore$extendedVertexViewInstalled) return;

        indexPool.bind(vertexArray);
        vertexArray.bindVertexBuffer(0, vbo.handle(), 0L, FlywheelIrisVertexLayout.EXT_STRIDE);
        vertexArray.bindAttributes(0, 0, FlywheelIrisVertexLayout.EXT_ATTRIBUTES);
        ci.cancel();
    }

    private static boolean rendercore$extendedPathActive() {
        return FlywheelIrisMeshAbiGate.isReady();
    }
}
