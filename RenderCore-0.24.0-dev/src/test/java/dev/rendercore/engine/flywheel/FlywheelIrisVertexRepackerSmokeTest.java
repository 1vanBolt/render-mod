package dev.rendercore.engine.flywheel;

import java.nio.ByteBuffer;

import org.lwjgl.system.MemoryUtil;

/** Byte-level contract test for the Iris TERRAIN -> Flywheel extended vertex repacker. */
public final class FlywheelIrisVertexRepackerSmokeTest {
    private FlywheelIrisVertexRepackerSmokeTest() {
    }

    public static void main(String[] args) {
        ByteBuffer source = ByteBuffer.allocate(4 + FlywheelIrisVertexRepacker.STRIDE * 2 + 3);
        ByteBuffer destination = ByteBuffer.allocate(8 + FlywheelIrisVertexRepacker.STRIDE * 2 + 5);
        int src = 4;
        int dst = 8;

        for (int vertex = 0; vertex < 2; vertex++) {
            int s = src + vertex * FlywheelIrisVertexRepacker.STRIDE;
            for (int i = 0; i < 32; i++) source.put(s + i, (byte) (i + vertex));

            // Iris source order: mc_Entity, midUV, tangent, midBlock.
            source.put(s + 32, (byte) 0x34);
            source.put(s + 33, (byte) 0x12);
            source.put(s + 34, (byte) 0x78);
            source.put(s + 35, (byte) 0x56);
            putFloat(source, s + 36, 0.25f + vertex);
            putFloat(source, s + 40, 0.75f + vertex);
            source.put(s + 44, (byte) -126);
            source.put(s + 45, (byte) -125);
            source.put(s + 46, (byte) 127);
            source.put(s + 47, (byte) -64);
            source.put(s + 48, (byte) 1);
            source.put(s + 49, (byte) 127);
            source.put(s + 50, (byte) 0xFF);
            source.put(s + 51, (byte) 42);
        }

        source.position(2);
        destination.position(3);
        FlywheelIrisVertexRepacker.repack(source, src, destination, dst, 2);
        require(source.position() == 2, "source position was modified");
        require(destination.position() == 3, "destination position was modified");

        for (int vertex = 0; vertex < 2; vertex++) {
            int s = src + vertex * FlywheelIrisVertexRepacker.STRIDE;
            int d = dst + vertex * FlywheelIrisVertexRepacker.STRIDE;
            for (int i = 0; i < 32; i++) {
                require(source.get(s + i) == destination.get(d + i),
                        "base vertex bytes changed at " + i);
            }
            require(getFloat(destination, d + 32) == 0.25f + vertex, "midU was not moved");
            require(getFloat(destination, d + 36) == 0.75f + vertex, "midV was not moved");
            require(Byte.toUnsignedInt(destination.get(d + 40)) == 0, "tangent X float-quantization mismatch");
            require(Byte.toUnsignedInt(destination.get(d + 41)) == 1, "tangent Y float-quantization mismatch");
            require(Byte.toUnsignedInt(destination.get(d + 42)) == 254, "tangent Z encoding mismatch");
            require(Byte.toUnsignedInt(destination.get(d + 43)) == 63, "tangent W encoding mismatch");
            require(Byte.toUnsignedInt(destination.get(d + 44)) == 129, "midBlock X encoding mismatch");
            require(Byte.toUnsignedInt(destination.get(d + 45)) == 255, "midBlock Y encoding mismatch");
            require(Byte.toUnsignedInt(destination.get(d + 46)) == 127, "midBlock Z encoding mismatch");
            require(destination.get(d + 47) == 42, "midBlock emission must be preserved");
            for (int i = 0; i < 4; i++) {
                require(destination.get(d + 48 + i) == source.get(s + 32 + i),
                        "mc_Entity bytes were not moved");
            }
        }

        verifyAllTangentByteValues();
        verifyAllMidBlockByteValues();

        verifyNativeMemoryEntryPoint(source, src, destination, dst);

        expectFailure(() -> FlywheelIrisVertexRepacker.repack(
                source, 0, destination, 0, -1), "negative count must fail");
        expectFailure(() -> FlywheelIrisVertexRepacker.repack(
                source, source.limit(), destination, 0, 1), "out-of-range source must fail");
        expectFailure(() -> FlywheelIrisVertexRepacker.repack(
                source, 0, source, 0, 1), "in-place repacking must fail");
    }

    private static void verifyNativeMemoryEntryPoint(ByteBuffer source,
                                                     int sourceOffset,
                                                     ByteBuffer expectedDestination,
                                                     int expectedOffset) {
        // NeoForge's Gradle runtime may set org.lwjgl.librarypath to its transient
        // native runner directory. CI has produced truncated copies there; let
        // LWJGL extract the matching native from the declared testRuntimeOnly jar.
        System.clearProperty("org.lwjgl.librarypath");
        ByteBuffer nativeSource = ByteBuffer.allocateDirect(FlywheelIrisVertexRepacker.STRIDE);
        ByteBuffer nativeDestination = ByteBuffer.allocateDirect(FlywheelIrisVertexRepacker.STRIDE);
        for (int i = 0; i < FlywheelIrisVertexRepacker.STRIDE; i++) {
            nativeSource.put(i, source.get(sourceOffset + i));
        }

        FlywheelIrisVertexRepacker.repackNative(
                nativeSource, MemoryUtil.memAddress(nativeDestination), 1);
        for (int i = 0; i < FlywheelIrisVertexRepacker.STRIDE; i++) {
            require(nativeDestination.get(i) == expectedDestination.get(expectedOffset + i),
                    "native repacker output differs at byte " + i);
        }

        expectFailure(() -> FlywheelIrisVertexRepacker.repackNative(
                ByteBuffer.allocate(FlywheelIrisVertexRepacker.STRIDE),
                MemoryUtil.memAddress(nativeDestination), 1),
                "heap source must fail closed");
    }

    private static void verifyAllTangentByteValues() {
        int count = 256;
        ByteBuffer source = ByteBuffer.allocate(count * FlywheelIrisVertexRepacker.STRIDE);
        ByteBuffer destination = ByteBuffer.allocate(count * FlywheelIrisVertexRepacker.STRIDE);
        for (int i = 0; i < count; i++) {
            source.put(i * FlywheelIrisVertexRepacker.STRIDE + 44, (byte) (i - 128));
        }
        FlywheelIrisVertexRepacker.repack(source, 0, destination, 0, count);
        for (int i = 0; i < count; i++) {
            int signed = (byte) (i - 128);
            float unpacked = signed * (1.0f / 127.0f);
            int expected = ((int) ((unpacked + 1.0f) * 127.0f)) & 0xFF;
            int actual = Byte.toUnsignedInt(
                    destination.get(i * FlywheelIrisVertexRepacker.STRIDE + 40));
            require(actual == expected, "tangent quantization mismatch for byte " + signed);
        }
    }

    private static void verifyAllMidBlockByteValues() {
        int count = 256;
        ByteBuffer source = ByteBuffer.allocate(count * FlywheelIrisVertexRepacker.STRIDE);
        ByteBuffer destination = ByteBuffer.allocate(count * FlywheelIrisVertexRepacker.STRIDE);
        for (int i = 0; i < count; i++) {
            source.put(i * FlywheelIrisVertexRepacker.STRIDE + 48, (byte) i);
        }
        FlywheelIrisVertexRepacker.repack(source, 0, destination, 0, count);
        for (int i = 0; i < count; i++) {
            int actual = Byte.toUnsignedInt(
                    destination.get(i * FlywheelIrisVertexRepacker.STRIDE + 44));
            require(actual == ((i + 128) & 0xFF), "midBlock quantization mismatch for byte " + i);
        }
    }

    private static void putFloat(ByteBuffer buffer, int offset, float value) {
        buffer.putInt(offset, Float.floatToRawIntBits(value));
    }

    private static float getFloat(ByteBuffer buffer, int offset) {
        return Float.intBitsToFloat(buffer.getInt(offset));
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
