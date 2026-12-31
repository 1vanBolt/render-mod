package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.PipelineProgramKey;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler.OitMode;

/** Table-driven checks for fail-closed Flywheel instancing key routing. */
public final class FlywheelInstancingKeyPolicySmokeTest {
    private FlywheelInstancingKeyPolicySmokeTest() {
    }

    public static void main(String[] args) {
        expect(null, false, false, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.NULL_KEY, null);
        expect(null, false, false, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.UNKNOWN_CONTEXT, null);

        expect(ContextShader.DEFAULT, false, false, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.NONE, FlywheelProgramRole.BLOCK);
        expect(ContextShader.DEFAULT, true, false, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.CUTOUT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        expect(ContextShader.DEFAULT, false, true, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.DEBUG_VARIANT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        for (OitMode mode : OitMode.values()) {
            if (mode != OitMode.OFF) {
                expect(ContextShader.DEFAULT, false, false, mode, false,
                        FlywheelInstancingKeyPolicy.Rejection.OIT_UNSUPPORTED, FlywheelProgramRole.BLOCK);
            }
        }
        expect(ContextShader.DEFAULT, false, false, OitMode.OFF, true,
                FlywheelInstancingKeyPolicy.Rejection.SHADOW_PASS_UNSUPPORTED, FlywheelProgramRole.BLOCK);
        expect(ContextShader.EMBEDDED, false, false, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.EMBEDDED_CONTEXT_UNSUPPORTED, FlywheelProgramRole.EMBEDDED);
        expect(ContextShader.CRUMBLING, false, false, OitMode.OFF, false,
                FlywheelInstancingKeyPolicy.Rejection.CRUMBLING_CONTEXT_UNSUPPORTED, FlywheelProgramRole.CRUMBLING);
        expect(ContextShader.DEFAULT, false, false, null, false,
                FlywheelInstancingKeyPolicy.Rejection.UNKNOWN_OIT_MODE, FlywheelProgramRole.BLOCK);
    }

    private static void expect(ContextShader context, boolean cutout, boolean debug,
                               OitMode oit, boolean shadow,
                               FlywheelInstancingKeyPolicy.Rejection expected,
                               FlywheelProgramRole expectedRole) {
        PipelineProgramKey key = context == null && expected == FlywheelInstancingKeyPolicy.Rejection.NULL_KEY
                ? null
                : new PipelineProgramKey(null, context, null, null, cutout, debug, oit);
        var decision = FlywheelInstancingKeyPolicy.inspect(key, shadow);
        require(decision.rejection() == expected,
                "expected rejection " + expected + " but got " + decision.rejection());
        require(decision.role() == expectedRole,
                "expected role " + expectedRole + " but got " + decision.role());
        require(decision.accepted() == (expected == FlywheelInstancingKeyPolicy.Rejection.NONE),
                "accepted flag must match rejection");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
