package dev.rendercore.engine.flywheel;

/**
 * Minecraft- and Flywheel-independent policy for the audited first instancing tier.
 * The live adapter converts a PipelineProgramKey into this immutable snapshot.
 */
public final class FlywheelInstancingKeySnapshotPolicy {
    private static final java.util.Set<String> SUPPORTED_INSTANCE_SHADERS = java.util.Set.of(
            "flywheel:instance/transformed.vert",
            "flywheel:instance/posed.vert",
            "flywheel:instance/oriented.vert");
    private static final String DEFAULT_VERTEX = "flywheel:material/default.vert";
    private static final String DEFAULT_FRAGMENT = "flywheel:material/default.frag";
    private static final String DEFAULT_LIGHT = "flywheel:light/smooth_when_embedded.glsl";

    private FlywheelInstancingKeySnapshotPolicy() {
    }

    public static Decision inspect(Snapshot snapshot) {
        if (snapshot == null) return reject(null, Rejection.NULL_KEY);
        if (!snapshot.instanceTypePresent()) return reject(null, Rejection.MISSING_INSTANCE_TYPE);
        if (!snapshot.instanceTypeIdentitySupported()) return reject(null, Rejection.UNSUPPORTED_INSTANCE_TYPE);
        if (snapshot.instanceVertexShader() == null) return reject(null, Rejection.MISSING_INSTANCE_SHADER);
        if (!SUPPORTED_INSTANCE_SHADERS.contains(snapshot.instanceVertexShader())) {
            return reject(null, Rejection.UNSUPPORTED_INSTANCE_SHADER);
        }

        if (snapshot.context() == null) return reject(null, Rejection.UNKNOWN_CONTEXT);
        Role role = switch (snapshot.context()) {
            case DEFAULT -> Role.BLOCK;
            case EMBEDDED -> Role.EMBEDDED;
            case CRUMBLING -> Role.CRUMBLING;
            case UNKNOWN -> null;
        };
        if (role == null) return reject(null, Rejection.UNKNOWN_CONTEXT);
        if (snapshot.shadowPass()) return reject(role, Rejection.SHADOW_PASS_UNSUPPORTED);
        if (role != Role.BLOCK) {
            return reject(role, role == Role.EMBEDDED
                    ? Rejection.EMBEDDED_CONTEXT_UNSUPPORTED
                    : Rejection.CRUMBLING_CONTEXT_UNSUPPORTED);
        }
        if (snapshot.vertexSource() == null || snapshot.fragmentSource() == null) {
            return reject(role, Rejection.MISSING_MATERIAL_SHADERS);
        }
        if (!DEFAULT_VERTEX.equals(snapshot.vertexSource())
                || !DEFAULT_FRAGMENT.equals(snapshot.fragmentSource())) {
            return reject(role, Rejection.NON_DEFAULT_MATERIAL_SHADERS);
        }
        if (snapshot.lightSource() == null) return reject(role, Rejection.MISSING_LIGHT_SHADER);
        if (!DEFAULT_LIGHT.equals(snapshot.lightSource())) {
            return reject(role, Rejection.NON_DEFAULT_LIGHT_SHADER);
        }
        if (snapshot.oitMode() == null) return reject(role, Rejection.UNKNOWN_OIT_MODE);
        if (!"OFF".equals(snapshot.oitMode())) return reject(role, Rejection.OIT_UNSUPPORTED);
        if (snapshot.useCutout()) return reject(role, Rejection.CUTOUT_UNSUPPORTED);
        if (snapshot.debugEnabled()) return reject(role, Rejection.DEBUG_VARIANT_UNSUPPORTED);
        return new Decision(role, Rejection.NONE);
    }

    private static Decision reject(Role role, Rejection rejection) {
        return new Decision(role, rejection);
    }

    public record Snapshot(boolean instanceTypePresent, boolean instanceTypeIdentitySupported,
                           String instanceVertexShader, Context context,
                           String vertexSource, String fragmentSource, String lightSource,
                           boolean shadowPass, String oitMode,
                           boolean useCutout, boolean debugEnabled) {
    }

    public record Decision(Role role, Rejection rejection) {
        public Decision {
            if (rejection == null || (rejection == Rejection.NONE && role == null)) {
                throw new IllegalArgumentException("invalid snapshot policy decision");
            }
        }

        public boolean accepted() {
            return rejection == Rejection.NONE;
        }
    }

    public enum Context {
        DEFAULT,
        EMBEDDED,
        CRUMBLING,
        UNKNOWN
    }

    public enum Role {
        BLOCK,
        EMBEDDED,
        CRUMBLING
    }

    public enum Rejection {
        NONE,
        NULL_KEY,
        MISSING_INSTANCE_TYPE,
        UNSUPPORTED_INSTANCE_TYPE,
        MISSING_INSTANCE_SHADER,
        UNSUPPORTED_INSTANCE_SHADER,
        UNKNOWN_CONTEXT,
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
        DEBUG_VARIANT_UNSUPPORTED,
        MALFORMED_KEY_METADATA
    }
}
