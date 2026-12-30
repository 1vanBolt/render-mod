package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.IntegerRepr;
import dev.engine_room.flywheel.api.layout.LayoutBuilder;

/** Verifies the adapter's canonical Flywheel layout signature format. */
public final class IrisFlywheelTier1DescriptorAdapterSmokeTest {
    private IrisFlywheelTier1DescriptorAdapterSmokeTest() {
    }

    public static void main(String[] args) {
        var transformed = LayoutBuilder.create()
                .vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
                .vector("overlay", IntegerRepr.SHORT, 2)
                .vector("light", FloatRepr.UNSIGNED_SHORT, 2)
                .matrix("pose", FloatRepr.FLOAT, 4)
                .build();
        String signature = IrisFlywheelTier1DescriptorAdapter.layoutSignature(transformed);
        require(signature.equals("size=76;align=4;color:normalized_ubyte[4]@0+4/0"
                        + "|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0"),
                "transformed layout signature must include exact offsets and padding: " + signature);

        var posed = LayoutBuilder.create()
                .vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
                .vector("overlay", IntegerRepr.SHORT, 2)
                .vector("light", FloatRepr.UNSIGNED_SHORT, 2)
                .matrix("pose", FloatRepr.FLOAT, 4)
                .matrix("normal", FloatRepr.FLOAT, 3)
                .build();
        require(IrisFlywheelTier1DescriptorAdapter.layoutSignature(posed).contains(
                        "normal:float_mat3@76+36/0"),
                "posed layout signature must attest the normal matrix tail");

        var oriented = LayoutBuilder.create()
                .vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
                .vector("overlay", IntegerRepr.SHORT, 2)
                .vector("light", FloatRepr.UNSIGNED_SHORT, 2)
                .vector("position", FloatRepr.FLOAT, 3)
                .vector("pivot", FloatRepr.FLOAT, 3)
                .vector("rotation", FloatRepr.FLOAT, 4)
                .build();
        require(IrisFlywheelTier1DescriptorAdapter.layoutSignature(oriented).equals(
                        "size=52;align=4;color:normalized_ubyte[4]@0+4/0"
                                + "|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0"
                                + "|position:float[3]@12+12/0|pivot:float[3]@24+12/0"
                                + "|rotation:float[4]@36+16/0"),
                "oriented layout signature must match the release layout");

        try {
            IrisFlywheelTier1DescriptorAdapter.layoutSignature(null);
            throw new AssertionError("null layout must fail closed");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
