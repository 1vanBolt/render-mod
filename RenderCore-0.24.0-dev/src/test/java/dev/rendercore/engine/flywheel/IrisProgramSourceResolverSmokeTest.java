package dev.rendercore.engine.flywheel;

import net.irisshaders.iris.shaderpack.loading.ProgramId;

/** Verifies Flywheel draw roles select the matching Iris world programs. */
public final class IrisProgramSourceResolverSmokeTest {
    private IrisProgramSourceResolverSmokeTest() {
    }

    public static void main(String[] args) {
        require(IrisProgramSourceResolver.selectProgramId(FlywheelProgramRole.BLOCK, false) == ProgramId.Block,
                "ordinary Flywheel geometry must use Iris gbuffers_block");
        require(IrisProgramSourceResolver.selectProgramId(FlywheelProgramRole.CRUMBLING, false) == ProgramId.DamagedBlock,
                "crumbling geometry must use Iris gbuffers_damagedblock");
        require(IrisProgramSourceResolver.selectProgramId(FlywheelProgramRole.BLOCK, true) == ProgramId.Shadow,
                "shadow rendering must use Iris shadow program");
        require(IrisProgramSourceResolver.selectProgramId(FlywheelProgramRole.CRUMBLING, true) == ProgramId.Shadow,
                "shadow program must take precedence over crumbling role");

        System.out.println("IrisProgramSourceResolverSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
