package dev.rendercore.engine.flywheel;

import org.lwjgl.system.MemoryUtil;

/** Initializes the optional Iris attribute tail for meshes without extended data. */
public final class FlywheelIrisExtendedVertexDefaults {
    public static final int EXTENSION_OFFSET = 32;
    public static final int EXTENSION_BYTES = 20;
    public static final int TANGENT_OFFSET = 40;
    public static final int MID_BLOCK_OFFSET = 44;
    public static final int MC_ENTITY_OFFSET = 48;

    private FlywheelIrisExtendedVertexDefaults() {
    }

    /**
     * Writes neutral values into every 52-byte vertex record's extension tail.
     * The caller must provide a valid writable native-memory range.
     */
    public static void initialize(long vertexData, int vertexCount) {
        if (vertexCount < 0) {
            throw new IllegalArgumentException("vertexCount must be non-negative");
        }
        if (vertexCount > 0 && vertexData == 0L) {
            throw new IllegalArgumentException("vertexData must be non-null for non-empty views");
        }

        for (int i = 0; i < vertexCount; i++) {
            long vertex = vertexData + (long) i * FlywheelIrisVertexRepacker.STRIDE;
            MemoryUtil.memSet(vertex + EXTENSION_OFFSET, 0, 8); // midpoint UV
            MemoryUtil.memSet(vertex + TANGENT_OFFSET, 0x7F, 3); // zero tangent XYZ
            MemoryUtil.memPutByte(vertex + TANGENT_OFFSET + 3, (byte) 0xFE); // handedness +1
            MemoryUtil.memSet(vertex + MID_BLOCK_OFFSET, 0x80, 3); // zero mid-block XYZ
            MemoryUtil.memPutByte(vertex + MID_BLOCK_OFFSET + 3, (byte) 0); // emission
            MemoryUtil.memPutLong(vertex + MC_ENTITY_OFFSET, 0L);
        }
    }
}
