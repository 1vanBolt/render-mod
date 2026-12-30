package dev.rendercore.engine.flywheel;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Repackages Iris 1.21.1 TERRAIN vertices into Flywheel's 52-byte extended layout.
 *
 * <p>The first 32 bytes (position/color/UV/light/normal) are byte-identical.
 * Iris' extended fields are reordered and encoded for Flywheel's extended
 * attribute: mid-UV, tangent, mid-block, then mc_Entity.</p>
 *
 * <p>No allocation is performed. Absolute ByteBuffer access leaves positions
 * unchanged. This implementation is limited to the verified Iris TERRAIN /
 * Flywheel EXT_LAYOUT contract.</p>
 */
public final class FlywheelIrisVertexRepacker {
    public static final int STRIDE = 52;

    private static final int BASE_BYTES = 32;
    private static final int IRIS_MC_ENTITY = 32;
    private static final int IRIS_MID_UV = 36;
    private static final int IRIS_TANGENT = 44;
    private static final int IRIS_MID_BLOCK = 48;

    private static final int FLW_MID_UV = 32;
    private static final int FLW_TANGENT = 40;
    private static final int FLW_MID_BLOCK = 44;
    private static final int FLW_MC_ENTITY = 48;

    private FlywheelIrisVertexRepacker() {
    }

    /**
     * Repackages {@code vertexCount} vertices. Offsets are absolute byte offsets
     * within each buffer; buffer positions are not modified.
     *
     * @throws IllegalArgumentException for negative offsets/count, insufficient
     *                                  remaining bytes, or identical buffers
     * @throws java.nio.ReadOnlyBufferException if destination is read-only
     */
    public static void repack(ByteBuffer source, int sourceOffset,
                              ByteBuffer destination, int destinationOffset,
                              int vertexCount) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destination, "destination");
        if (source == destination) {
            throw new IllegalArgumentException("source and destination buffers must be distinct");
        }
        if (sourceOffset < 0 || destinationOffset < 0 || vertexCount < 0) {
            throw new IllegalArgumentException("offsets and vertexCount must be non-negative");
        }

        final int byteCount;
        try {
            byteCount = Math.multiplyExact(vertexCount, STRIDE);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("vertex byte count overflow", overflow);
        }
        if (sourceOffset > source.limit() - byteCount
                || destinationOffset > destination.limit() - byteCount) {
            throw new IllegalArgumentException("vertex range exceeds buffer limit");
        }

        for (int vertex = 0; vertex < vertexCount; vertex++) {
            int src = sourceOffset + vertex * STRIDE;
            int dst = destinationOffset + vertex * STRIDE;

            // Position, color, UV0, packed light and packed normal.
            copy(source, src, destination, dst, BASE_BYTES);

            // mc_midTexCoord: Iris offset 36 -> Flywheel extended float bits at 32.
            copy(source, src + IRIS_MID_UV, destination, dst + FLW_MID_UV, 8);

            // at_tangent: signed normalized bytes [-127,127] -> unsigned [0,254].
            // NormI8.unpack(component)+1 followed by NormI8.pack is a +127 shift.
            for (int component = 0; component < 4; component++) {
                int signed = source.get(src + IRIS_TANGENT + component);
                destination.put(dst + FLW_TANGENT + component, (byte) (signed + 127));
            }

            // at_midBlock: shift XYZ byte lanes by +128; preserve emission in W.
            for (int component = 0; component < 3; component++) {
                int unsigned = Byte.toUnsignedInt(source.get(src + IRIS_MID_BLOCK + component));
                destination.put(dst + FLW_MID_BLOCK + component, (byte) (unsigned + 128));
            }
            destination.put(dst + FLW_MID_BLOCK + 3,
                    source.get(src + IRIS_MID_BLOCK + 3));

            // mc_Entity: two shorts, copied without changing bit representation.
            copy(source, src + IRIS_MC_ENTITY, destination, dst + FLW_MC_ENTITY, 4);
        }
    }

    private static void copy(ByteBuffer source, int sourceOffset,
                             ByteBuffer destination, int destinationOffset, int length) {
        for (int i = 0; i < length; i++) {
            destination.put(destinationOffset + i, source.get(sourceOffset + i));
        }
    }
}
