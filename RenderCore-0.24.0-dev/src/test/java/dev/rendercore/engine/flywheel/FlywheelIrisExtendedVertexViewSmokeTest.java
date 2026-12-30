package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.lib.vertex.PosTexNormalVertexView;
import org.lwjgl.system.MemoryUtil;

/** Verifies safe extension defaults and full-record copying for Flywheel mesh uploads. */
public final class FlywheelIrisExtendedVertexViewSmokeTest {
    private FlywheelIrisExtendedVertexViewSmokeTest() {
    }

    public static void main(String[] args) {
        long sourceMemory = MemoryUtil.nmemAlloc(FlywheelIrisVertexLayout.EXT_STRIDE * 2L);
        long destinationMemory = MemoryUtil.nmemAlloc(FlywheelIrisVertexLayout.EXT_STRIDE * 2L);
        long vanillaMemory = MemoryUtil.nmemAlloc(PosTexNormalVertexView.STRIDE * 2L);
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
            assertLane(sourceMemory, 40, 0x7F, "tangent X neutral");
            assertLane(sourceMemory, 43, 0xFE, "tangent handedness +1");
            assertLane(sourceMemory, 44, 0x80, "midBlock neutral");
            assertLane(sourceMemory, 47, 0x00, "emission neutral");
            assertLane(sourceMemory, 48, 0x00, "entity neutral");
            assertLane(sourceMemory + FlywheelIrisVertexLayout.EXT_STRIDE, 43, 0xFE,
                    "second vertex tangent handedness +1");

            // MeshTree creates PosTexNormalVertexView meshes, which write only
            // Flywheel's common attributes and do not know Iris extension fields.
            PosTexNormalVertexView vanillaMeshView = new PosTexNormalVertexView();
            vanillaMeshView.ptr(vanillaMemory);
            vanillaMeshView.vertexCount(2);
            vanillaMeshView.x(0, 1.25f);
            vanillaMeshView.y(0, -2.5f);
            vanillaMeshView.z(0, 3.75f);
            vanillaMeshView.u(0, 0.5f);
            vanillaMeshView.v(0, 0.75f);
            vanillaMeshView.normalX(0, 0.0f);
            vanillaMeshView.normalY(0, 1.0f);
            vanillaMeshView.normalZ(0, 0.0f);
            vanillaMeshView.writeAll(source);
            assertLane(sourceMemory, 40, 0x7F, "generic MeshTree mesh tangent XYZ remains neutral");
            assertLane(sourceMemory, 43, 0xFE, "generic MeshTree mesh tangent handedness remains +1");
            assertLane(sourceMemory, 44, 0x80, "generic MeshTree mesh midBlock remains neutral");
            assertLane(sourceMemory, 48, 0x00, "generic MeshTree mesh mc_Entity remains neutral");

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
            MemoryUtil.nmemFree(vanillaMemory);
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
