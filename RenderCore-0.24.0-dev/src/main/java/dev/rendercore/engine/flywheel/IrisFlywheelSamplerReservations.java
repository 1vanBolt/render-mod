package dev.rendercore.engine.flywheel;

import com.mojang.blaze3d.platform.GlStateManager;
import net.irisshaders.iris.gl.sampler.SamplerHolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Plans Iris reservations and external sampler uniform assignments for the
 * Flywheel 1.0.7-48 OpenGL instancing ABI.
 *
 * <p>Flywheel owns the actual GL_TEXTURE_BUFFER bindings. Iris only needs to
 * reserve their units and assign the linked sampler uniforms to those units.</p>
 */
public final class IrisFlywheelSamplerReservations {
    public static final int INSTANCE_BUFFER_UNIT = 4;
    public static final int LIGHT_LUT_UNIT = 5;
    public static final int LIGHT_SECTIONS_UNIT = 6;

    private static final String INSTANCES = "_flw_instances";
    private static final String BASE_VERTEX = "_flw_baseVertex";
    private static final String BASE_INSTANCE = "_flw_baseInstance";
    private static final String LIGHT_LUT = "_flw_lightLut";
    private static final String LIGHT_SECTIONS = "_flw_lightSections";

    private IrisFlywheelSamplerReservations() {
    }

    public static Plan inspect(int program, Set<Integer> irisReservedUnits) {
        Objects.requireNonNull(irisReservedUnits, "irisReservedUnits");
        return inspect(irisReservedUnits, name ->
                GlStateManager._glGetUniformLocation(program, name) >= 0);
    }

    static Plan inspect(Set<Integer> irisReservedUnits, Set<String> activeUniforms) {
        Objects.requireNonNull(activeUniforms, "activeUniforms");
        return inspect(irisReservedUnits, activeUniforms::contains);
    }

    private static Plan inspect(Set<Integer> irisReservedUnits, UniformLookup uniforms) {
        Objects.requireNonNull(irisReservedUnits, "irisReservedUnits");
        boolean instances = uniforms.has(INSTANCES);
        boolean baseVertex = uniforms.has(BASE_VERTEX);
        boolean baseInstance = uniforms.has(BASE_INSTANCE);

        int signatureMarkers = (instances ? 1 : 0) + (baseVertex ? 1 : 0) + (baseInstance ? 1 : 0);
        // A single coincidental shaderpack uniform name is not enough to claim
        // Flywheel ownership. Two markers indicate a partial internal ABI and
        // must fail closed; all three are required for instancing.
        if (signatureMarkers < 2) {
            return Plan.notFlywheel(irisReservedUnits);
        }

        if (!(instances && baseVertex && baseInstance)) {
            return Plan.rejected(irisReservedUnits,
                    "incomplete Flywheel instancing signature: expected _flw_instances, _flw_baseVertex and _flw_baseInstance");
        }

        LinkedHashSet<Integer> reserved = new LinkedHashSet<>(irisReservedUnits);
        List<ExternalSampler> externalSamplers = new ArrayList<>();
        // The instance buffer sampler is part of every instancing program.
        reserved.add(INSTANCE_BUFFER_UNIT);
        externalSamplers.add(new ExternalSampler(INSTANCE_BUFFER_UNIT, INSTANCES));

        // Texture units retain independent bindings per texture target. Flywheel
        // binds T5/T6 as texture buffers unconditionally, but those bindings do
        // not conflict with Iris samplers of other targets unless the corresponding
        // Flywheel samplerBuffer uniform is active in this linked program.
        if (uniforms.has(LIGHT_LUT)) {
            reserved.add(LIGHT_LUT_UNIT);
            externalSamplers.add(new ExternalSampler(LIGHT_LUT_UNIT, LIGHT_LUT));
        }
        if (uniforms.has(LIGHT_SECTIONS)) {
            reserved.add(LIGHT_SECTIONS_UNIT);
            externalSamplers.add(new ExternalSampler(LIGHT_SECTIONS_UNIT, LIGHT_SECTIONS));
        }

        return Plan.flywheel(reserved, externalSamplers);
    }

    public static void registerExternalSamplers(int program, Set<Integer> reservedUnits,
                                                 SamplerHolder samplerHolder) {
        Objects.requireNonNull(samplerHolder, "samplerHolder");
        Plan plan = inspect(program, reservedUnits);
        if (plan.rejected()) {
            throw new IllegalStateException(plan.failure());
        }
        if (!plan.flywheelInstancing()) {
            return;
        }
        for (ExternalSampler sampler : plan.externalSamplers()) {
            if (!reservedUnits.contains(sampler.unit())) {
                throw new IllegalStateException("Flywheel sampler unit " + sampler.unit()
                        + " was not reserved before Iris sampler allocation");
            }
            samplerHolder.addExternalSampler(sampler.unit(), sampler.uniformName());
        }
    }

    public record ExternalSampler(int unit, String uniformName) {
        public ExternalSampler {
            if (unit < 0) throw new IllegalArgumentException("unit must be non-negative");
            if (uniformName == null || uniformName.isBlank()) {
                throw new IllegalArgumentException("uniformName must not be blank");
            }
        }
    }

    public record Plan(boolean flywheelInstancing, boolean rejected,
                       Set<Integer> reservedUnits, List<ExternalSampler> externalSamplers,
                       String failure) {
        public Plan {
            reservedUnits = Collections.unmodifiableSet(new LinkedHashSet<>(reservedUnits));
            externalSamplers = List.copyOf(externalSamplers);
        }

        private static Plan notFlywheel(Set<Integer> reserved) {
            return new Plan(false, false, reserved, List.of(), null);
        }

        private static Plan rejected(Set<Integer> reserved, String failure) {
            return new Plan(false, true, reserved, List.of(), failure);
        }

        private static Plan flywheel(Set<Integer> reserved, List<ExternalSampler> samplers) {
            return new Plan(true, false, reserved, samplers, null);
        }
    }

    @FunctionalInterface
    private interface UniformLookup {
        boolean has(String name);
    }
}
