package dev.rendercore.engine.flywheel;

/** Pure mapping between Flywheel draw roles and the Iris shaderpack program family. */
public final class FlywheelIrisProgramMapping {
    private FlywheelIrisProgramMapping() {
    }

    public enum Program {
        BLOCK,
        EMBEDDED,
        DAMAGED_BLOCK,
        SHADOW
    }

    public static Program select(FlywheelProgramRole role, boolean shadowPass) {
        if (role == null) throw new IllegalArgumentException("role must not be null");
        if (shadowPass) return Program.SHADOW;
        return switch (role) {
            case BLOCK -> Program.BLOCK;
            case EMBEDDED -> Program.TERRAIN;
            case CRUMBLING -> Program.DAMAGED_BLOCK;
        };
    }
}
