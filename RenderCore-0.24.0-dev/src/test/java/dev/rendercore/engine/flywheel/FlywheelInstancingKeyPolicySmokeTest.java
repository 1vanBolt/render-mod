package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.LightShader;
import dev.engine_room.flywheel.api.material.MaterialShaders;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.OitMode;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Proxy;

/** Table-driven checks for fail-closed Flywheel instancing key routing. */
public final class FlywheelInstancingKeyPolicySmokeTest {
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
    private static final MaterialShaders DEFAULT_SHADERS = shaders(
            "material/default.vert", "material/default.frag");
    private static final MaterialShaders CUSTOM_SHADERS = shaders(
            "example/custom.vert", "example/custom.frag");
    private static final LightShader DEFAULT_LIGHT = light("light/smooth_when_embedded.glsl");
    private static final LightShader CUSTOM_LIGHT = light("light/custom.glsl");

    private FlywheelInstancingKeyPolicySmokeTest() {
    }

    public static void main(String[] args) {
        expect(null, false, FlywheelInstancingKeyPolicy.Rejection.NULL_KEY, null);

        expect(key(null, DEFAULT_LIGHT, DEFAULT_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.UNKNOWN_CONTEXT, null);
        expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, DEFAULT_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.NONE, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, CUSTOM_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.NON_DEFAULT_MATERIAL_SHADERS, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, null, DEFAULT_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.MISSING_LIGHT_SHADER, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, CUSTOM_LIGHT, DEFAULT_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.NON_DEFAULT_LIGHT_SHADER, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, null, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.MISSING_MATERIAL_SHADERS, FlywheelProgramRole.BLOCK);

        expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, DEFAULT_SHADERS, true, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.CUTOUT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, DEFAULT_SHADERS, false, true, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.DEBUG_VARIANT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        for (OitMode mode : OitMode.values()) {
            if (mode != OitMode.OFF) {
                expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, DEFAULT_SHADERS, false, false, mode), false,
                        FlywheelInstancingKeyPolicy.Rejection.OIT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
            }
        }
        expect(key(ContextShader.DEFAULT, DEFAULT_LIGHT, DEFAULT_SHADERS, false, false, OitMode.OFF), true,
                FlywheelInstancingKeyPolicy.Rejection.SHADOW_PASS_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        expect(key(ContextShader.EMBEDDED, DEFAULT_LIGHT, DEFAULT_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.EMBEDDED_CONTEXT_UNSUPPORTED, FlywheelProgramRole.EMBEDDED);
        expect(key(ContextShader.CRUMBLING, DEFAULT_LIGHT, DEFAULT_SHADERS, false, false, OitMode.OFF), false,
                FlywheelInstancingKeyPolicy.Rejection.CRUMBLING_CONTEXT_UNSUPPORTED, FlywheelProgramRole.CRUMBLING);
    }

    private static PipelineProgramKey key(ContextShader context, LightShader light, MaterialShaders shaders,
                                          boolean cutout, boolean debug, OitMode oit) {
        return new PipelineProgramKey(INSTANCE_TYPE, context, light, shaders, cutout, debug, oit);
    }

    private static MaterialShaders shaders(String vertex, String fragment) {
        return new MaterialShaders() {
            @Override
            public ResourceLocation vertexSource() {
                return ResourceLocation.fromNamespaceAndPath("flywheel", vertex);
            }

            @Override
            public ResourceLocation fragmentSource() {
                return ResourceLocation.fromNamespaceAndPath("flywheel", fragment);
            }
        };
    }

    private static LightShader light(String source) {
        return () -> ResourceLocation.fromNamespaceAndPath("flywheel", source);
    }

    private static void expect(PipelineProgramKey key, boolean shadow,
                               FlywheelInstancingKeyPolicy.Rejection expected,
                               FlywheelProgramRole expectedRole) {
        var decision = FlywheelInstancingKeyPolicy.inspect(key, shadow);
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
