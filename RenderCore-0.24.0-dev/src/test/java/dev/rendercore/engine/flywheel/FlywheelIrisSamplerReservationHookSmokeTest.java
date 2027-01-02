package dev.rendercore.engine.flywheel;

import java.util.Set;

/** Dependency-free checks for the active Iris constructor hook decision point. */
public final class FlywheelIrisSamplerReservationHookSmokeTest {
    private static final Set<Integer> IRIS_RESERVED = Set.of(0, 1, 2);

    private FlywheelIrisSamplerReservationHookSmokeTest() {
    }

    public static void main(String[] args) {
        Set<Integer> ordinary = FlywheelIrisSamplerReservationHook.reservedUnits(
                "shaderpack:terrain", 16, IRIS_RESERVED);
        if (!ordinary.equals(IRIS_RESERVED)) {
            throw new AssertionError("ordinary Iris program reservations changed: " + ordinary);
        }

        String ownedName = "rendercore_flywheel_terrain";
        try (FlywheelIrisShaderCreationScope.Scope ignored =
                     FlywheelIrisShaderCreationScope.enter(ownedName)) {
            Set<Integer> owned = FlywheelIrisSamplerReservationHook.reservedUnits(
                    ownedName, 16, IRIS_RESERVED);
            if (!owned.equals(Set.of(0, 1, 2, 4, 5, 6))) {
                throw new AssertionError("owned Flywheel program did not reserve T4-T6: " + owned);
            }

            Set<Integer> mismatched = FlywheelIrisSamplerReservationHook.reservedUnits(
                    ownedName + "_other", 16, IRIS_RESERVED);
            if (!mismatched.equals(IRIS_RESERVED)) {
                throw new AssertionError("mismatched constructor name gained Flywheel reservations: "
                        + mismatched);
            }
        }

        Set<Integer> afterClose = FlywheelIrisSamplerReservationHook.reservedUnits(
                "rendercore_flywheel_terrain", 16, IRIS_RESERVED);
        if (!afterClose.equals(IRIS_RESERVED)) {
            throw new AssertionError("Flywheel reservations leaked beyond creation scope: " + afterClose);
        }

        boolean rejected = false;
        try (FlywheelIrisShaderCreationScope.Scope ignored =
                     FlywheelIrisShaderCreationScope.enter(ownedName)) {
            try {
                FlywheelIrisSamplerReservationHook.reservedUnits(ownedName, 6, IRIS_RESERVED);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
        }
        if (!rejected) {
            throw new AssertionError("unit limit below Flywheel T6 was not rejected");
        }

        System.out.println("FlywheelIrisSamplerReservationHookSmokeTest: PASS");
    }
}
