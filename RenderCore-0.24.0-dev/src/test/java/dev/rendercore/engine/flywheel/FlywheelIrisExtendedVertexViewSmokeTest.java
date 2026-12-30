package dev.rendercore.engine.flywheel;

import org.lwjgl.system.MemoryUtil;

/** Verifies safe extension defaults and full-record copying for Flywheel mesh uploads. */
public final class FlywheelIrisExtendedVertexViewSmokeTest {
    private FlywheelIrisExtendedVertexViewSmokeTest() {
    }

    public static void main(String[] args) {
        long sourceMemory = MemoryUtil.nmemAlloc(FlywheelIrisVertexLayout.EXT_STRIDE * 2L);
        long destinationMemory = MemoryUtil.nmemAlloc(FlywheelIrisVertexLayout.EXT_STRIDE * 2L);
        try {
            MemoryUtil.memSet(sourceMemory, 0xCC, FlywheelIrisVertexLayout.EXT_STRIDE * 2L);
            MemoryUtil.memSet(destinationMemory, 0xEE, FlywheelIrisVertexLayout.EXT_STRIDE * 2L);

            FlywheelIrisExtendedVertexView source = new FlywheelIrisExtendedVertexView();
            source.ptr(sourceMemory);
            source.vertexCount(2);

            // vertexCount() must initialize the extension region for ordinary
            // meshes that only write DefaultVertexList's vanilla attributes.
            assertLane(sourceMemory, 32, 0x00, "midU low");
            assertLane(sourceMemory, 36, 0x00, "midV low");
            assertLane(sourceMemory, 40, 0x7F, "tangent neutral");
            assertLane(sourceMemory, 44, 0x80, "midBlock neutral");
            assertLane(sourceMemory, 47, 0x00, "emission neutral");
            assertLane(sourceMemory, 48, 0x00, "entity neutral");
            assertLane(sourceMemory + FlywheelIrisVertexLayout.EXT_STRIDE, 40, 0x7F,
                    "second vertex tangent neutral");

            // Model a mesh produced by MeshHelper: its same-class view copy
            // must overwrite all neutral extension bytes with the repacked data.
            for (int i = 32; i < FlywheelIrisVertexLayout.EXT_STRIDE; i++) {
                MemoryUtil.memPutByte(sourceMemory + i, (byte) (i * 3));
            }
            FlywheelIrisExtendedVertexView destination = new FlywheelIrisExtendedVertexView();
            destination.ptr(destinationMemory);
            destination.vertexCount(2);
            source.writeAll(destination);

            for (int i = 0; i < FlywheelIrisVertexLayout.EXT_STRIDE * 2; i++) {
                require(MemoryUtil.memGetByte(destinationMemory + i)
                                == MemoryUtil.memGetByte(sourceMemory + i),
                        "same-class vertex copy lost byte " + i);
            }
        } finally {
            MemoryUtil.nmemFree(sourceMemory);
            MemoryUtil.nmemFree(destinationMemory);
        }
    }

    private static void assertLane(long address, int offset, int expected, String description) {
        int actual = Byte.toUnsignedInt(MemoryUtil.memGetByte(address + offset));
        require(actual == expected, description + " expected 0x"
                + Integer.toHexString(expected) + " but was 0x" + Integer.toHexString(actual));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
