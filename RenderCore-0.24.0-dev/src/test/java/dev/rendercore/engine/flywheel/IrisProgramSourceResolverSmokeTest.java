package dev.rendercore.engine.flywheel;

/** Verifies Flywheel draw roles select the matching Iris source and derived program families. */
public final class IrisProgramSourceResolverSmokeTest {
    private IrisProgramSourceResolverSmokeTest() {
    }

    public static void main(String[] args) {
        require(FlywheelIrisProgramMapping.sourceProgram(FlywheelProgramRole.BLOCK, false)
                        == FlywheelIrisProgramMapping.Program.BLOCK,
                "ordinary Flywheel geometry must source Iris Block");
        require(FlywheelIrisProgramMapping.shaderProgram(FlywheelProgramRole.BLOCK, false)
                        == FlywheelIrisProgramMapping.Program.BLOCK,
                "ordinary Flywheel geometry must compile as Iris Block");

        require(FlywheelIrisProgramMapping.sourceProgram(FlywheelProgramRole.EMBEDDED, false)
                        == FlywheelIrisProgramMapping.Program.BLOCK,
                "embedded Flywheel geometry must inherit the Iris Block source");
        require(FlywheelIrisProgramMapping.shaderProgram(FlywheelProgramRole.EMBEDDED, false)
                        == FlywheelIrisProgramMapping.Program.TERRAIN,
                "embedded Flywheel geometry must compile as Iris Terrain");

        require(FlywheelIrisProgramMapping.sourceProgram(FlywheelProgramRole.CRUMBLING, false)
                        == FlywheelIrisProgramMapping.Program.DAMAGED_BLOCK,
                "crumbling geometry must source Iris DamagedBlock");
        require(FlywheelIrisProgramMapping.shaderProgram(FlywheelProgramRole.CRUMBLING, false)
                        == FlywheelIrisProgramMapping.Program.DAMAGED_BLOCK,
                "crumbling geometry must compile as Iris DamagedBlock");

        require(FlywheelIrisProgramMapping.sourceProgram(FlywheelProgramRole.EMBEDDED, true)
                        == FlywheelIrisProgramMapping.Program.SHADOW,
                "shadow source must take precedence over embedded context");
        require(FlywheelIrisProgramMapping.shaderProgram(FlywheelProgramRole.CRUMBLING, true)
                        == FlywheelIrisProgramMapping.Program.SHADOW,
                "shadow shader must take precedence over crumbling context");

        System.out.println("IrisProgramSourceResolverSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
