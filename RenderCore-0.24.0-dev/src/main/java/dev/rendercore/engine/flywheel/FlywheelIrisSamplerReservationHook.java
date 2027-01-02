package dev.rendercore.engine.flywheel;

import java.util.Objects;
import java.util.Set;

/**
 * Narrow decision point for a future Iris ExtendedShader constructor hook.
 * It combines the exact shader-name scope with the pure reservation policy.
 * This class does not modify Iris or GL state and is not itself a Mixin.
 */
public final class FlywheelIrisSamplerReservationHook {
    private FlywheelIrisSamplerReservationHook() {
    }

    /**
     * Extends Iris reservations only while the matching synchronous shader
     * creation scope is active on this thread. All other Iris programs retain
     * their original reservation set.
     */
    public static Set<Integer> reservedUnits(
            String constructorShaderName,
            int maxTextureUnits,
            Set<Integer> irisReservedUnits) {
        Objects.requireNonNull(irisReservedUnits, "irisReservedUnits");
        boolean owned = FlywheelIrisShaderCreationScope.owns(constructorShaderName);
        return FlywheelIrisSamplerReservationPolicy.reservedUnits(
                irisReservedUnits, maxTextureUnits, owned);
    }
}
