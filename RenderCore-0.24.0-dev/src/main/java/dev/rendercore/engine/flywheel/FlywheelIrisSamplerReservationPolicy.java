package dev.rendercore.engine.flywheel;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Pure policy for the Iris sampler units that must remain unavailable to Iris'
 * dynamic sampler allocator when a RenderCore Flywheel vertex program is used.
 *
 * <p>This policy is deliberately not wired into Iris or a Mixin. The caller
 * must positively identify a RenderCore-owned Flywheel program before passing
 * {@code true}; ordinary Iris programs must always pass {@code false}.</p>
 */
public final class FlywheelIrisSamplerReservationPolicy {
    private static final Set<Integer> FLYWHEEL_VERTEX_UNITS = Set.of(4, 5, 6);

    private FlywheelIrisSamplerReservationPolicy() {
    }

    /**
     * Returns Iris' original reservations, optionally extended with the
     * Flywheel instancing vertex sampler units.
     *
     * @param irisReservedUnits Iris' existing reserved units (normally 0, 1, 2)
     * @param maxTextureUnits   fragment-stage texture unit limit reported by GL
     * @param renderCoreFlywheelProgram true only for a positively identified
     *                                  RenderCore-owned Flywheel shader
     * @throws IllegalArgumentException if a reserved unit is outside the limit
     */
    public static Set<Integer> reservedUnits(
            Set<Integer> irisReservedUnits,
            int maxTextureUnits,
            boolean renderCoreFlywheelProgram) {
        Objects.requireNonNull(irisReservedUnits, "irisReservedUnits");
        if (maxTextureUnits < 0) {
            throw new IllegalArgumentException("maxTextureUnits must not be negative");
        }

        LinkedHashSet<Integer> result = new LinkedHashSet<>();
        for (Integer unit : irisReservedUnits) {
            if (unit == null || unit < 0 || unit >= maxTextureUnits) {
                throw new IllegalArgumentException("Iris reserved unit outside texture-unit limit: " + unit);
            }
            result.add(unit);
        }

        if (renderCoreFlywheelProgram) {
            for (int unit : FLYWHEEL_VERTEX_UNITS) {
                if (unit >= maxTextureUnits) {
                    throw new IllegalArgumentException(
                            "Flywheel vertex sampler unit " + unit
                                    + " exceeds texture-unit limit " + maxTextureUnits);
                }
                result.add(unit);
            }
        }

        return Collections.unmodifiableSet(result);
    }

    /**
     * Models Iris' first-fit dynamic sampler allocation for policy smoke tests.
     * This is not a replacement for Iris' ProgramSamplers.Builder.
     */
    public static int[] firstAvailableUnits(Set<Integer> reservedUnits, int maxTextureUnits, int count) {
        Objects.requireNonNull(reservedUnits, "reservedUnits");
        if (maxTextureUnits < 0 || count < 0) {
            throw new IllegalArgumentException("limits and count must not be negative");
        }
        for (Integer unit : reservedUnits) {
            if (unit == null || unit < 0 || unit >= maxTextureUnits) {
                throw new IllegalArgumentException("reserved unit outside texture-unit limit: " + unit);
            }
        }

        int[] allocated = new int[count];
        int cursor = 0;
        for (int i = 0; i < count; i++) {
            while (cursor < maxTextureUnits && reservedUnits.contains(cursor)) {
                cursor++;
            }
            if (cursor >= maxTextureUnits) {
                throw new IllegalArgumentException("not enough dynamic texture units");
            }
            allocated[i] = cursor++;
        }
        return allocated;
    }
}
