package dev.rendercore.engine.flywheel;

import java.util.Arrays;
import java.util.Set;

/** Standalone checks for the isolated Iris/Flywheel sampler reservation policy. */
public final class FlywheelIrisSamplerReservationPolicySmokeTest {
    private FlywheelIrisSamplerReservationPolicySmokeTest() {
    }

    public static void main(String[] args) {
        Set<Integer> iris = Set.of(0, 1, 2);

        Set<Integer> ordinary = FlywheelIrisSamplerReservationPolicy.reservedUnits(iris, 16, false);
        require(ordinary.equals(iris), "ordinary Iris program must retain the original reservation set");

        Set<Integer> flywheel = FlywheelIrisSamplerReservationPolicy.reservedUnits(iris, 16, true);
        require(flywheel.equals(Set.of(0, 1, 2, 4, 5, 6)),
                "Flywheel program must reserve only its three additional vertex sampler units");

        int[] allocation = FlywheelIrisSamplerReservationPolicy.firstAvailableUnits(flywheel, 16, 8);
        require(Arrays.equals(allocation, new int[]{3, 7, 8, 9, 10, 11, 12, 13}),
                "dynamic sampler allocation must skip T4-T6");

        require(FlywheelIrisSamplerReservationPolicy.firstAvailableUnits(ordinary, 16, 5)[3] == 6,
                "ordinary Iris allocation must not inherit Flywheel reservations");

        expectFailure(() -> FlywheelIrisSamplerReservationPolicy.reservedUnits(iris, 6, true),
                "Flywheel T6 must be rejected when outside the device limit");
        expectFailure(() -> FlywheelIrisSamplerReservationPolicy.firstAvailableUnits(
                Set.of(0, 1, 2, 3), 5, 2),
                "allocation must fail when dynamic units are exhausted");

        Set<Integer> immutable = FlywheelIrisSamplerReservationPolicy.reservedUnits(iris, 16, true);
        expectFailure(() -> immutable.add(9), "returned reservation set must be immutable");

        System.out.println("FlywheelIrisSamplerReservationPolicySmokeTest: PASS");
    }

    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException | UnsupportedOperationException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
