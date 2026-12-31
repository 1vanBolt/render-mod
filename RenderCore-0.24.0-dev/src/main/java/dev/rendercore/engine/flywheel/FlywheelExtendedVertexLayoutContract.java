package dev.rendercore.engine.flywheel;

/**
 * Expected byte layout for Iris 1.21.1 TERRAIN vertices copied into Flywheel's
 * extended instancing vertex view. Pure validation logic; no GL or MC classes.
 */
public final class FlywheelExtendedVertexLayoutContract {
    public static final int STRIDE = 52;
    public static final int POSITION = 0;
    public static final int COLOR = 12;
    public static final int UV0 = 16;
    public static final int UV2 = 24;
    public static final int NORMAL = 28;
    public static final int MC_ENTITY = 32;
    public static final int MID_TEX_COORD = 36;
    public static final int TANGENT = 44;
    public static final int MID_BLOCK = 48;

    private FlywheelExtendedVertexLayoutContract() {
    }

    public enum Failure {
        NONE,
        STRIDE,
        POSITION,
        COLOR,
        UV0,
        UV2,
        NORMAL,
        MC_ENTITY,
        MID_TEX_COORD,
        TANGENT,
        MID_BLOCK
    }

    public record Snapshot(int stride, int position, int color, int uv0, int uv2, int normal,
                           int mcEntity, int midTexCoord, int tangent, int midBlock) {
    }

    public static Failure validate(Snapshot layout) {
        if (layout == null) return Failure.STRIDE;
        if (layout.stride() != STRIDE) return Failure.STRIDE;
        if (layout.position() != POSITION) return Failure.POSITION;
        if (layout.color() != COLOR) return Failure.COLOR;
        if (layout.uv0() != UV0) return Failure.UV0;
        if (layout.uv2() != UV2) return Failure.UV2;
        if (layout.normal() != NORMAL) return Failure.NORMAL;
        if (layout.mcEntity() != MC_ENTITY) return Failure.MC_ENTITY;
        if (layout.midTexCoord() != MID_TEX_COORD) return Failure.MID_TEX_COORD;
        if (layout.tangent() != TANGENT) return Failure.TANGENT;
        if (layout.midBlock() != MID_BLOCK) return Failure.MID_BLOCK;
        return Failure.NONE;
    }
}
