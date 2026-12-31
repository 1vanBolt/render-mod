package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;

/**
 * Adapter from Flywheel's runtime program key to the dependency-free first-tier policy.
 *
 * <p>Acceptance is only a shader-key preflight. It does not certify per-material
 * blend/depth/overlay/light uniforms, fog composition, or final GL linkage; those
 * remain separate gates before a backend may claim support.</p>
 */
public final class FlywheelInstancingKeyPolicy {
    private FlywheelInstancingKeyPolicy() {
    }

    public static Decision inspect(PipelineProgramKey key, boolean shadowPass) {
        if (key == null) {
            var result = FlywheelInstancingKeySnapshotPolicy.inspect(null);
            return new Decision(null, null, result.rejection());
        }

        try {
            var context = context(key.contextShader());
            var instanceType = key.instanceType();
            String instanceVertexShader = instanceType == null || instanceType.vertexShader() == null
                    ? null : instanceType.vertexShader().toString();
            boolean knownInstanceType = instanceType == InstanceTypes.TRANSFORMED
                    || instanceType == InstanceTypes.POSED
                    || instanceType == InstanceTypes.ORIENTED;
            var shaders = key.materialShaders();
            String vertex = shaders == null || shaders.vertexSource() == null
                    ? null : shaders.vertexSource().toString();
            String fragment = shaders == null || shaders.fragmentSource() == null
                    ? null : shaders.fragmentSource().toString();
            var lightShader = key.light();
            String light = lightShader == null || lightShader.source() == null
                    ? null : lightShader.source().toString();

            var snapshot = new FlywheelInstancingKeySnapshotPolicy.Snapshot(
                    instanceType != null,
                    knownInstanceType,
                    instanceVertexShader,
                    context,
                    vertex,
                    fragment,
                    light,
                    shadowPass,
                    key.oit() == null ? null : key.oit().name(),
                    key.useCutout(),
                    key.debugEnabled());
            var result = FlywheelInstancingKeySnapshotPolicy.inspect(snapshot);
            return new Decision(key, role(result.role()), result.rejection());
        } catch (LinkageError | RuntimeException exception) {
            return new Decision(key, null,
                    FlywheelInstancingKeySnapshotPolicy.Rejection.MALFORMED_KEY_METADATA);
        }
    }

    private static FlywheelInstancingKeySnapshotPolicy.Context context(ContextShader context) {
        if (context == null) return FlywheelInstancingKeySnapshotPolicy.Context.UNKNOWN;
        return switch (context) {
            case DEFAULT -> FlywheelInstancingKeySnapshotPolicy.Context.DEFAULT;
            case EMBEDDED -> FlywheelInstancingKeySnapshotPolicy.Context.EMBEDDED;
            case CRUMBLING -> FlywheelInstancingKeySnapshotPolicy.Context.CRUMBLING;
        };
    }

    private static FlywheelProgramRole role(FlywheelInstancingKeySnapshotPolicy.Role role) {
        if (role == null) return null;
        return switch (role) {
            case BLOCK -> FlywheelProgramRole.BLOCK;
            case EMBEDDED -> FlywheelProgramRole.EMBEDDED;
            case CRUMBLING -> FlywheelProgramRole.CRUMBLING;
        };
    }

    public record Decision(PipelineProgramKey key, FlywheelProgramRole role,
                           FlywheelInstancingKeySnapshotPolicy.Rejection rejection) {
        public Decision {
            if (rejection == null || (rejection == FlywheelInstancingKeySnapshotPolicy.Rejection.NONE
                    && (key == null || role == null))) {
                throw new IllegalArgumentException("invalid Flywheel key policy decision");
            }
        }

        public boolean accepted() {
            return rejection == FlywheelInstancingKeySnapshotPolicy.Rejection.NONE;
        }
    }
}
