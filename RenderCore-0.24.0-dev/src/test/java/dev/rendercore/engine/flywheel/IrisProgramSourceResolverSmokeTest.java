package dev.rendercore.engine.flywheel;

/** Verifies Flywheel draw roles select the matching Iris world program family. */
public final class IrisProgramSourceResolverSmokeTest {
    private IrisProgramSourceResolverSmokeTest() {
    }

    public static void main(String[] args) {
        require(FlywheelIrisProgramMapping.select(FlywheelProgramRole.BLOCK, false)
                        == FlywheelIrisProgramMapping.Program.BLOCK,
                "ordinary Flywheel geometry must use Iris Block");
        require(FlywheelIrisProgramMapping.select(FlywheelProgramRole.EMBEDDED, false)
                        == FlywheelIrisProgramMapping.Program.TERRAIN,
                "embedded Flywheel geometry must use Iris Terrain");
        require(FlywheelIrisProgramMapping.select(FlywheelProgramRole.CRUMBLING, false)
                        == FlywheelIrisProgramMapping.Program.DAMAGED_BLOCK,
                "crumbling geometry must use Iris DamagedBlock");
        require(FlywheelIrisProgramMapping.select(FlywheelProgramRole.BLOCK, true)
                        == FlywheelIrisProgramMapping.Program.SHADOW,
                "shadow rendering must use Iris Shadow");
        require(FlywheelIrisProgramMapping.select(FlywheelProgramRole.CRUMBLING, true)
                        == FlywheelIrisProgramMapping.Program.SHADOW,
                "shadow program must take precedence over crumbling role");

        System.out.println("IrisProgramSourceResolverSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
