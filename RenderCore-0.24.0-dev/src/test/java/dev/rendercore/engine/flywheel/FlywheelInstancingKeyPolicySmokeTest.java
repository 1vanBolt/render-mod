package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.OitMode;

import java.lang.reflect.Proxy;

/** Table-driven checks for fail-closed Flywheel instancing key routing. */
public final class FlywheelInstancingKeyPolicySmokeTest {
    private static final String DEFAULT_VERTEX = "flywheel:material/default.vert";
    private static final String DEFAULT_FRAGMENT = "flywheel:material/default.frag";
    private static final String DEFAULT_LIGHT = "flywheel:light/smooth_when_embedded.glsl";

    private static final InstanceType<?> INSTANCE_TYPE = (InstanceType<?>) Proxy.newProxyInstance(
            InstanceType.class.getClassLoader(), new Class<?>[]{InstanceType.class},
            (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                if (type == boolean.class) return false;
                if (type == int.class) return 0;
                if (type == long.class) return 0L;
                if (type == float.class) return 0.0f;
                if (type == double.class) return 0.0d;
                return null;
            });

    private FlywheelInstancingKeyPolicySmokeTest() {
    }

    public static void main(String[] args) {
        expect(null, false, null, null, null,
                FlywheelInstancingKeyPolicy.Rejection.NULL_KEY, null);

        expect(key(null, false, false, OitMode.OFF), false, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.UNKNOWN_CONTEXT, null);
        expect(new PipelineProgramKey(null, ContextShader.DEFAULT, null, null, false, false, OitMode.OFF),
                false, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.MISSING_INSTANCE_TYPE, null);

        expect(key(ContextShader.DEFAULT, false, false, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.NONE, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, false, false, OitMode.OFF), false,
                "flywheel:example/custom.vert", "flywheel:example/custom.frag", DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.NON_DEFAULT_MATERIAL_SHADERS, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, false, false, OitMode.OFF), false,
                null, null, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.MISSING_MATERIAL_SHADERS, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, false, false, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, "flywheel:light/custom.glsl",
                FlywheelInstancingKeyPolicy.Rejection.NON_DEFAULT_LIGHT_SHADER, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, false, false, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, null,
                FlywheelInstancingKeyPolicy.Rejection.MISSING_LIGHT_SHADER, FlywheelProgramRole.BLOCK);

        expect(key(ContextShader.DEFAULT, true, false, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.CUTOUT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, false, true, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.DEBUG_VARIANT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        for (OitMode mode : OitMode.values()) {
            if (mode != OitMode.OFF) {
                expect(key(ContextShader.DEFAULT, false, false, mode), false,
                        DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                        FlywheelInstancingKeyPolicy.Rejection.OIT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
            }
        }
        expect(key(ContextShader.DEFAULT, false, false, OitMode.OFF), true,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.SHADOW_PASS_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.EMBEDDED, false, false, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.EMBEDDED_CONTEXT_UNSUPPORTED, FlywheelProgramRole.EMBEDDED);
        expect(key(ContextShader.CRUMBLING, false, false, OitMode.OFF), false,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                FlywheelInstancingKeyPolicy.Rejection.CRUMBLING_CONTEXT_UNSUPPORTED, FlywheelProgramRole.CRUMBLING);
    }

    private static PipelineProgramKey key(ContextShader context, boolean cutout, boolean debug, OitMode oit) {
        return new PipelineProgramKey(INSTANCE_TYPE, context, null, null, cutout, debug, oit);
    }

    private static void expect(PipelineProgramKey key, boolean shadow, String vertex, String fragment, String light,
                               FlywheelInstancingKeyPolicy.Rejection expected,
                               FlywheelProgramRole expectedRole) {
        var decision = FlywheelInstancingKeyPolicy.inspectResolvedSources(key, shadow, vertex, fragment, light);
        require(decision.rejection() == expected,
                "expected rejection " + expected + " but got " + decision.rejection());
        require(decision.role() == expectedRole,
                "expected role " + expectedRole + " but got " + decision.role());
        require(decision.accepted() == (expected == FlywheelInstancingKeyPolicy.Rejection.NONE),
                "accepted flag must match rejection");
        if (key != null) {
            require(decision.key() == key, "policy must preserve the original Flywheel cache key");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
