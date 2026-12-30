package dev.rendercore.engine.flywheel;

/** Verifies the incomplete Flywheel fragment path is rejected rather than silently discarded. */
public final class IrisFlywheelFragmentStageGateSmokeTest {
    private IrisFlywheelFragmentStageGateSmokeTest() {
    }

    public static void main(String[] args) {
        var missing = IrisFlywheelFragmentStageGate.inspect(null);
        require(!missing.accepted(), "null fragment source must be rejected");
        require(missing.failure() == IrisFlywheelFragmentStageGate.Failure.MISSING_FLYWHEEL_FRAGMENT,
                "null fragment source should report MISSING_FLYWHEEL_FRAGMENT");

        var blank = IrisFlywheelFragmentStageGate.inspect("  \n\t");
        require(!blank.accepted(), "blank fragment source must be rejected");
        require(blank.failure() == IrisFlywheelFragmentStageGate.Failure.MISSING_FLYWHEEL_FRAGMENT,
                "blank fragment source should report MISSING_FLYWHEEL_FRAGMENT");

        var present = IrisFlywheelFragmentStageGate.inspect(
                "void main() { outColor = vec4(1.0); }");
        require(!present.accepted(), "present Flywheel fragment source must not be silently ignored");
        require(present.failure()
                        == IrisFlywheelFragmentStageGate.Failure.FRAGMENT_COMPOSITION_NOT_IMPLEMENTED,
                "present fragment source should report FRAGMENT_COMPOSITION_NOT_IMPLEMENTED");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
