package dev.rendercore.engine.flywheel;

import org.lwjgl.system.MemoryUtil;

/** Verifies neutral extension defaults and full-record copy semantics without loading Minecraft/Flywheel. */
public final class FlywheelIrisExtendedVertexViewSmokeTest {
    private FlywheelIrisExtendedVertexViewSmokeTest() {
    }

    public static void main(String[] args) {
        long source = MemoryUtil.nmemAlloc(FlywheelIrisVertexRepacker.STRIDE * 2L + 8L);
        long destination = MemoryUtil.nmemAlloc(FlywheelIrisVertexRepacker.STRIDE * 2L + 8L);
        try {
            MemoryUtil.memSet(source, 0xCC, FlywheelIrisVertexRepacker.STRIDE * 2L + 8L);
            MemoryUtil.memSet(destination, 0xEE, FlywheelIrisVertexRepacker.STRIDE * 2L + 8L);

            FlywheelIrisExtendedVertexDefaults.initialize(source, 2);
            assertNeutral(source, 0);
            assertNeutral(source, 1);
            for (int i = 0; i < 8; i++) {
                assertByte(source, FlywheelIrisVertexRepacker.STRIDE * 2 + i, 0xCC,
                        "guard after final vertex");
            }

            // A generic Flywheel mesh writes only the common 32-byte prefix.
            // Its writes must not disturb the preinitialized extension lane.
            MemoryUtil.memSet(source, 0x35, 32);
            MemoryUtil.memSet(source + FlywheelIrisVertexRepacker.STRIDE, 0x57, 32);
            assertNeutral(source, 0);
            assertNeutral(source, 1);

            // Flywheel's same-class VertexView fast path is a full-record memCopy.
            MemoryUtil.memCopy(source, destination, FlywheelIrisVertexRepacker.STRIDE * 2L);
            for (int i = 0; i < FlywheelIrisVertexRepacker.STRIDE * 2; i++) {
                require(MemoryUtil.memGetByte(destination + i) == MemoryUtil.memGetByte(source + i),
                        "full-record copy lost byte " + i);
            }

            expectFailure(() -> FlywheelIrisExtendedVertexDefaults.initialize(source, -1),
                    "negative vertex count must fail");
            expectFailure(() -> FlywheelIrisExtendedVertexDefaults.initialize(0L, 1),
                    "non-empty view with null pointer must fail");
        } finally {
            MemoryUtil.nmemFree(source);
            MemoryUtil.nmemFree(destination);
        }
    }

    private static void assertNeutral(long address, int vertexIndex) {
        long vertex = address + (long) vertexIndex * FlywheelIrisVertexRepacker.STRIDE;
        for (int i = 32; i < 40; i++) assertByte(vertex, i, 0x00, "mid-UV");
        for (int i = 40; i < 43; i++) assertByte(vertex, i, 0x7F, "tangent XYZ");
        assertByte(vertex, 43, 0xFE, "tangent handedness +1");
        for (int i = 44; i < 47; i++) assertByte(vertex, i, 0x80, "mid-block XYZ");
        assertByte(vertex, 47, 0x00, "block emission");
        for (int i = 48; i < 52; i++) assertByte(vertex, i, 0x00, "mc_Entity");
    }

    private static void assertByte(long base, int offset, int expected, String description) {
        int actual = Byte.toUnsignedInt(MemoryUtil.memGetByte(base + offset));
        require(actual == expected, description + " expected 0x"
                + Integer.toHexString(expected) + " but was 0x" + Integer.toHexString(actual));
    }

    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
        } catch (RuntimeException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
