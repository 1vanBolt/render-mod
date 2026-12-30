package dev.rendercore.engine.flywheel;

import java.util.Set;

/** Pure checks for the active-uniform-driven Iris/Flywheel sampler ABI plan. */
public final class IrisFlywheelSamplerReservationsSmokeTest {
    private static final Set<Integer> IRIS_RESERVED = Set.of(0, 1, 2);

    private IrisFlywheelSamplerReservationsSmokeTest() {
    }

    public static void main(String[] args) {
        ignoresOrdinaryIrisPrograms();
        reservesOnlyActiveInstancingSamplers();
        reservesOptionalEmbeddedLightSamplersIndependently();
        rejectsPartialFlywheelSignatures();
        doesNotMutateIrisReservedSet();
        System.out.println("IrisFlywheelSamplerReservationsSmokeTest: PASS");
    }

    private static void ignoresOrdinaryIrisPrograms() {
        var plan = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("colortex0", "depthtex0", "shadowtex0", "dhDepthTex"));
        require(!plan.flywheelInstancing() && !plan.rejected(),
                "ordinary Iris program must not be treated as Flywheel");
        require(plan.reservedUnits().equals(IRIS_RESERVED),
                "ordinary Iris reserved units must remain unchanged");
        require(plan.externalSamplers().isEmpty(),
                "ordinary Iris program must not register external Flywheel samplers");

        var coincidentalName = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "colortex0"));
        require(!coincidentalName.flywheelInstancing() && !coincidentalName.rejected(),
                "one coincidental internal-looking uniform must not break an ordinary shaderpack");
    }

    private static void reservesOnlyActiveInstancingSamplers() {
        var plan = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "_flw_baseVertex", "_flw_baseInstance",
                        "colortex0", "shadowtex0", "dhDepthTex"));
        require(plan.flywheelInstancing() && !plan.rejected(),
                "complete instancing signature must be accepted");
        require(plan.reservedUnits().equals(Set.of(0, 1, 2, 4)),
                "only the active instance sampler T4 should be reserved when light samplers are optimized out");
        require(plan.externalSamplers().size() == 1
                        && plan.externalSamplers().get(0).unit() == 4
                        && plan.externalSamplers().get(0).uniformName().equals("_flw_instances"),
                "instance texture buffer must be registered as external T4 sampler");
    }

    private static void reservesOptionalEmbeddedLightSamplersIndependently() {
        var plan = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "_flw_baseVertex", "_flw_baseInstance",
                        "_flw_lightLut"));
        require(plan.reservedUnits().equals(Set.of(0, 1, 2, 4, 5)),
                "T5 should be reserved when its light LUT sampler is active; T6 remains available");
        require(plan.externalSamplers().size() == 2,
                "active instance and light LUT samplers must be registered");

        var sectionsOnly = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "_flw_baseVertex", "_flw_baseInstance",
                        "_flw_lightSections"));
        require(sectionsOnly.reservedUnits().equals(Set.of(0, 1, 2, 4, 6)),
                "T6 should be reserved independently when only the light-section sampler is active");
        require(sectionsOnly.externalSamplers().size() == 2
                        && sectionsOnly.externalSamplers().get(1).unit() == 6,
                "active light-section sampler must be registered on T6");

        var full = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "_flw_baseVertex", "_flw_baseInstance",
                        "_flw_lightLut", "_flw_lightSections"));
        require(full.reservedUnits().equals(Set.of(0, 1, 2, 4, 5, 6)),
                "full embedded-light ABI must reserve T4-T6");
        require(full.externalSamplers().size() == 3,
                "all active instance and embedded-light samplers must be registered");
    }

    private static void rejectsPartialFlywheelSignatures() {
        var missingBase = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "_flw_baseInstance"));
        require(missingBase.rejected(), "partial Flywheel ABI must fail closed");
        var missingSampler = IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_baseVertex", "_flw_baseInstance"));
        require(missingSampler.rejected(), "missing instance sampler must fail closed");
    }

    private static void doesNotMutateIrisReservedSet() {
        IrisFlywheelSamplerReservations.inspect(IRIS_RESERVED,
                Set.of("_flw_instances", "_flw_baseVertex", "_flw_baseInstance"));
        require(IRIS_RESERVED.equals(Set.of(0, 1, 2)),
                "Iris immutable reserved set must not be mutated");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
