package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.OitMode;

import java.util.Objects;
import java.util.Optional;

/**
 * Conservative, key-aware routing policy for the first Iris/Flywheel instancing tier.
 *
 * <p>The first candidate is restricted to Flywheel's audited default material
 * shader pair and smooth-when-embedded light shader. The complete
 * PipelineProgramKey remains Flywheel's cache key; this class never collapses
 * material, light, or instance-type variants into one entry.</p>
 *
 * <p>Acceptance is only a shader-key preflight. It does not certify per-material
 * blend/depth/overlay/light uniforms, fog composition, or final GL linkage; those
 * remain separate gates before a backend may claim support.</p>
 */
public final class FlywheelInstancingKeyPolicy {
    private static final String DEFAULT_VERTEX = "flywheel:material/default.vert";
    private static final String DEFAULT_FRAGMENT = "flywheel:material/default.frag";
    private static final String DEFAULT_LIGHT = "flywheel:light/smooth_when_embedded.glsl";

    private FlywheelInstancingKeyPolicy() {
    }

    /**
     * Production entry point. Resource identifiers are reduced to stable strings
     * here so the policy core can be tested without bootstrapping Minecraft classes.
     */
    public static Decision inspect(PipelineProgramKey key, boolean shadowPass) {
        if (key == null) {
            return Decision.reject(null, null, Rejection.NULL_KEY);
        }

        String vertex = key.materialShaders() == null || key.materialShaders().vertexSource() == null
                ? null : key.materialShaders().vertexSource().toString();
        String fragment = key.materialShaders() == null || key.materialShaders().fragmentSource() == null
                ? null : key.materialShaders().fragmentSource().toString();
        String light = key.light() == null || key.light().source() == null
                ? null : key.light().source().toString();

        return inspectResolvedSources(key, shadowPass, vertex, fragment, light);
    }

    /**
     * Pure policy core. Package-private so smoke tests can exercise exact resource
     * identities without needing Minecraft's ResourceLocation runtime.
     */
    static Decision inspectResolvedSources(PipelineProgramKey key, boolean shadowPass,
                                           String vertexSource, String fragmentSource, String lightSource) {
        if (key == null) {
            return Decision.reject(null, null, Rejection.NULL_KEY);
        }
        if (key.instanceType() == null) {
            return Decision.reject(key, null, Rejection.MISSING_INSTANCE_TYPE);
        }

        FlywheelProgramRole role = roleFor(key.contextShader());
        if (role == null) {
            return Decision.reject(key, null, Rejection.UNKNOWN_CONTEXT);
        }
        if (shadowPass) {
            return Decision.reject(key, role, Rejection.SHADOW_PASS_UNSUPPORTED);
        }
        if (role != FlywheelProgramRole.BLOCK) {
            return Decision.reject(key, role, switch (role) {
                case EMBEDDED -> Rejection.EMBEDDED_CONTEXT_UNSUPPORTED;
                case CRUMBLING -> Rejection.CRUMBLING_CONTEXT_UNSUPPORTED;
                case BLOCK -> throw new AssertionError();
            });
        }
        if (vertexSource == null || fragmentSource == null) {
            return Decision.reject(key, role, Rejection.MISSING_MATERIAL_SHADERS);
        }
        if (!DEFAULT_VERTEX.equals(vertexSource) || !DEFAULT_FRAGMENT.equals(fragmentSource)) {
            return Decision.reject(key, role, Rejection.NON_DEFAULT_MATERIAL_SHADERS);
        }
        if (lightSource == null) {
            return Decision.reject(key, role, Rejection.MISSING_LIGHT_SHADER);
        }
        if (!DEFAULT_LIGHT.equals(lightSource)) {
            return Decision.reject(key, role, Rejection.NON_DEFAULT_LIGHT_SHADER);
        }
        if (key.oit() == null) {
            return Decision.reject(key, role, Rejection.UNKNOWN_OIT_MODE);
        }
        if (key.oit() != OitMode.OFF) {
            return Decision.reject(key, role, Rejection.OIT_UNSUPPORTED);
        }
        if (key.useCutout()) {
            return Decision.reject(key, role, Rejection.CUTOUT_UNSUPPORTED);
        }
        if (key.debugEnabled()) {
            return Decision.reject(key, role, Rejection.DEBUG_VARIANT_UNSUPPORTED);
        }
        return Decision.accept(key, role);
    }

    private static FlywheelProgramRole roleFor(ContextShader context) {
        if (context == null) return null;
        return switch (context) {
            case DEFAULT -> FlywheelProgramRole.BLOCK;
            case EMBEDDED -> FlywheelProgramRole.EMBEDDED;
            case CRUMBLING -> FlywheelProgramRole.CRUMBLING;
        };
    }

    public record Decision(PipelineProgramKey key, FlywheelProgramRole role,
                           Rejection rejection) {
        public Decision {
            if (rejection == Rejection.NONE && (key == null || role == null)) {
                throw new IllegalArgumentException("accepted decision requires a key and role");
            }
        }

        public boolean accepted() {
            return rejection == Rejection.NONE;
        }

        public Optional<FlywheelProgramRole> resolvedRole() {
            return Optional.ofNullable(role);
        }

        private static Decision accept(PipelineProgramKey key, FlywheelProgramRole role) {
            return new Decision(Objects.requireNonNull(key), Objects.requireNonNull(role), Rejection.NONE);
        }

        private static Decision reject(PipelineProgramKey key, FlywheelProgramRole role, Rejection rejection) {
            return new Decision(key, role, Objects.requireNonNull(rejection));
        }
    }

    public enum Rejection {
        NONE,
        NULL_KEY,
        UNKNOWN_CONTEXT,
        MISSING_INSTANCE_TYPE,
        MISSING_MATERIAL_SHADERS,
        NON_DEFAULT_MATERIAL_SHADERS,
        MISSING_LIGHT_SHADER,
        NON_DEFAULT_LIGHT_SHADER,
        SHADOW_PASS_UNSUPPORTED,
        EMBEDDED_CONTEXT_UNSUPPORTED,
        CRUMBLING_CONTEXT_UNSUPPORTED,
        UNKNOWN_OIT_MODE,
        OIT_UNSUPPORTED,
        CUTOUT_UNSUPPORTED,
        DEBUG_VARIANT_UNSUPPORTED
    }
}
