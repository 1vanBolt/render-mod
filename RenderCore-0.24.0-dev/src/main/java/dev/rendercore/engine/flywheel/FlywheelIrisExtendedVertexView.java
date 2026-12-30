package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.lib.math.DataPacker;
import dev.engine_room.flywheel.lib.vertex.AbstractVertexView;
import dev.engine_room.flywheel.lib.vertex.DefaultVertexList;
import org.lwjgl.system.MemoryUtil;

/**
 * Vertex view for the 52-byte Iris TERRAIN → Flywheel extended record.
 * The view class is deliberately shared by MeshHelper and MeshPool so
 * Flywheel's VertexView same-class bulk-copy path preserves every byte.
 */
public final class FlywheelIrisExtendedVertexView extends AbstractVertexView implements DefaultVertexList {
    public static final long STRIDE = FlywheelIrisVertexLayout.EXT_STRIDE;

    @Override
    public long stride() {
        return STRIDE;
    }

    /**
     * Initialize the extension tail before Flywheel writes a mesh. Ordinary
     * views populate only the vanilla prefix; Iris-repacked same-class views
     * subsequently overwrite all 52 bytes through Flywheel's bulk-copy path.
     */
    @Override
    public void vertexCount(int vertexCount) {
        FlywheelIrisExtendedVertexDefaults.initialize(ptr, vertexCount);
        super.vertexCount(vertexCount);
    }

    @Override public float x(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE); }
    @Override public float y(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE + 4); }
    @Override public float z(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE + 8); }
    @Override public float r(int i) { return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 12)); }
    @Override public float g(int i) { return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 13)); }
    @Override public float b(int i) { return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 14)); }
    @Override public float a(int i) { return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 15)); }
    @Override public float u(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE + 16); }
    @Override public float v(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE + 20); }
    @Override public int light(int i) { return MemoryUtil.memGetInt(ptr + (long) i * STRIDE + 24); }
    @Override public float normalX(int i) { return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 28)); }
    @Override public float normalY(int i) { return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 29)); }
    @Override public float normalZ(int i) { return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + (long) i * STRIDE + 30)); }

    @Override public void x(int i, float value) { MemoryUtil.memPutFloat(ptr + (long) i * STRIDE, value); }
    @Override public void y(int i, float value) { MemoryUtil.memPutFloat(ptr + (long) i * STRIDE + 4, value); }
    @Override public void z(int i, float value) { MemoryUtil.memPutFloat(ptr + (long) i * STRIDE + 8, value); }
    @Override public void r(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 12, DataPacker.packNormU8(value)); }
    @Override public void g(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 13, DataPacker.packNormU8(value)); }
    @Override public void b(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 14, DataPacker.packNormU8(value)); }
    @Override public void a(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 15, DataPacker.packNormU8(value)); }
    @Override public void u(int i, float value) { MemoryUtil.memPutFloat(ptr + (long) i * STRIDE + 16, value); }
    @Override public void v(int i, float value) { MemoryUtil.memPutFloat(ptr + (long) i * STRIDE + 20, value); }
    @Override public void light(int i, int value) { MemoryUtil.memPutInt(ptr + (long) i * STRIDE + 24, value); }
    @Override public void normalX(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 28, DataPacker.packNormI8(value)); }
    @Override public void normalY(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 29, DataPacker.packNormI8(value)); }
    @Override public void normalZ(int i, float value) { MemoryUtil.memPutByte(ptr + (long) i * STRIDE + 30, DataPacker.packNormI8(value)); }

    public float midU(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE + 32); }
    public float midV(int i) { return MemoryUtil.memGetFloat(ptr + (long) i * STRIDE + 36); }
    public int packedTangent(int i) { return MemoryUtil.memGetInt(ptr + (long) i * STRIDE + 40); }
    public int packedMidBlock(int i) { return MemoryUtil.memGetInt(ptr + (long) i * STRIDE + 44); }
    public short mcEntityX(int i) { return MemoryUtil.memGetShort(ptr + (long) i * STRIDE + 48); }
    public short mcEntityY(int i) { return MemoryUtil.memGetShort(ptr + (long) i * STRIDE + 50); }
}
