package dev.rendercore.engine.flywheel;

/** Maps Flywheel draw contexts to both the Iris source and shader program IDs. */
public final class FlywheelIrisProgramMapping {
    private FlywheelIrisProgramMapping() {
    }

    public enum Program {
        BLOCK,
        TERRAIN,
        DAMAGED_BLOCK,
        SHADOW
    }

    /** Source program whose shaderpack stages/directives seed the derived Flywheel program. */
    public static Program sourceProgram(FlywheelProgramRole role, boolean shadowPass) {
        if (role == null) throw new IllegalArgumentException("role must not be null");
        if (shadowPass) return Program.SHADOW;
        return switch (role) {
            case BLOCK, EMBEDDED -> Program.BLOCK;
            case CRUMBLING -> Program.DAMAGED_BLOCK;
        };
    }

    /** Program ID passed to Iris' shader factory for the final derived program. */
    public static Program shaderProgram(FlywheelProgramRole role, boolean shadowPass) {
        if (role == null) throw new IllegalArgumentException("role must not be null");
        if (shadowPass) return Program.SHADOW;
        return switch (role) {
            case BLOCK -> Program.BLOCK;
            case EMBEDDED -> Program.TERRAIN;
            case CRUMBLING -> Program.DAMAGED_BLOCK;
        };
    }
}
