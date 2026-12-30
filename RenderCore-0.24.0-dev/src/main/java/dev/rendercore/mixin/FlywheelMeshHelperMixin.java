package dev.rendercore.mixin;

import com.mojang.blaze3d.vertex.MeshData;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import dev.engine_room.flywheel.lib.model.SimpleQuadMesh;
import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import dev.rendercore.engine.flywheel.FlywheelIrisExtendedVertexLayout;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexLayout;
import dev.rendercore.engine.flywheel.FlywheelIrisVertexRepacker;
import dev.rendercore.engine.flywheel.FlywheelIrisExtendedVertexView;
import dev.rendercore.engine.flywheel.IrisFlywheelExtendedVertexLayout;
import dev.rendercore.logging.RenderCoreLog;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

/**
 * Converts Iris TERRAIN MeshData into RenderCore's 52-byte Flywheel vertex view.
 * Disabled unless a complete Iris-aware Flywheel backend explicitly activates
 * the extended vertex ABI.
 */
@Mixin(targets = "dev.engine_room.flywheel.lib.model.baked.MeshHelper", remap = false)
public abstract class FlywheelMeshHelperMixin {
    @Inject(method = "blockVerticesToMesh", at = @At("HEAD"), cancellable = true, remap = false)
    private static void rendercore$convertIrisTerrainMesh(
            MeshData data,
            String meshDescriptor,
            CallbackInfoReturnable<SimpleQuadMesh> cir) {
        if (!FlywheelIrisBridgeLifecycle.isExtendedVertexFormatActive()) return;

        MemoryBlock destination = null;
        try {
            if (!IrisApi.getInstance().isShaderPackInUse()
                    || IrisFlywheelExtendedVertexLayout.inspect()
                    != dev.rendercore.engine.flywheel.FlywheelExtendedVertexLayoutContract.Failure.NONE) {
                return;
            }

            MeshData.DrawState drawState = data.drawState();
            if (drawState.format() != IrisVertexFormats.TERRAIN
                    || drawState.format().getVertexSize() != FlywheelIrisVertexRepacker.STRIDE) {
                RenderCoreLog.warn("FlywheelMeshHelperMixin rejected non-Iris TERRAIN source format");
                return;
            }

            int vertexCount = drawState.vertexCount();
            if (vertexCount <= 0) return;
            long byteCount = Math.multiplyExact((long) vertexCount, FlywheelIrisVertexLayout.EXT_STRIDE);
            if (byteCount > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Iris extended mesh exceeds ByteBuffer addressable size");
            }

            ByteBuffer source = data.vertexBuffer();
            if (source == null || !source.isDirect()
                    || source.remaining() < byteCount) {
                throw new IllegalArgumentException("Iris TERRAIN source buffer is not a complete direct vertex range");
            }

            destination = MemoryBlock.mallocTracked(byteCount);
            FlywheelIrisVertexRepacker.repackNative(source, destination.ptr(), vertexCount);

            FlywheelIrisExtendedVertexView view = new FlywheelIrisExtendedVertexView();
            view.ptr(destination.ptr());
            view.vertexCount(vertexCount);
            view.nativeMemoryOwner(destination);
            cir.setReturnValue(new SimpleQuadMesh(view, meshDescriptor));
        } catch (RuntimeException | LinkageError failure) {
            if (destination != null) destination.free();
            RenderCoreLog.warn("FlywheelMeshHelperMixin failed closed: " + failure);
        }
    }
}
