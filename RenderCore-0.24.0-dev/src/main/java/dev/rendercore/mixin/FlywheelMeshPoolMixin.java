package dev.rendercore.mixin;

import dev.engine_room.flywheel.backend.engine.IndexPool;
import dev.engine_room.flywheel.backend.engine.MeshPool;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;
import dev.engine_room.flywheel.lib.vertex.VertexView;
import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import dev.rendercore.engine.flywheel.FlywheelIrisExtendedVertexLayout;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexLayout;
import net.irisshaders.iris.api.v0.IrisApi;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Switches MeshPool's upload view and VBO attribute binding as one gated unit.
 */
@Mixin(value = MeshPool.class, remap = false)
public abstract class FlywheelMeshPoolMixin {
    @Shadow @Final @Mutable private VertexView vertexView;
    @Shadow @Final private GlBuffer vbo;
    @Shadow @Final private IndexPool indexPool;

    @Inject(method = "<init>()V", at = @At("TAIL"), remap = false)
    private void rendercore$installExtendedUploadView(CallbackInfo ci) {
        if (rendercore$extendedPathActive()) {
            vertexView = FlywheelIrisVertexLayout.createVertexView();
        }
    }

    @Inject(method = "bind(Ldev/engine_room/flywheel/backend/gl/array/GlVertexArray;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void rendercore$bindExtendedVertexLayout(GlVertexArray vertexArray, CallbackInfo ci) {
        if (!rendercore$extendedPathActive()) return;

        indexPool.bind(vertexArray);
        vertexArray.bindVertexBuffer(0, vbo.handle(), 0L, FlywheelIrisVertexLayout.EXT_STRIDE);
        vertexArray.bindAttributes(0, 0, FlywheelIrisVertexLayout.EXT_ATTRIBUTES);
        ci.cancel();
    }

    private static boolean rendercore$extendedPathActive() {
        return FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive()
                && IrisApi.getInstance().isShaderPackInUse()
                && FlywheelIrisExtendedVertexLayout.inspect()
                == dev.rendercore.engine.flywheel.FlywheelExtendedVertexLayoutContract.Failure.NONE;
    }
}
