package dev.rendercore.engine.flywheel;

import static dev.rendercore.engine.flywheel.FlywheelInstancingKeySnapshotPolicy.Context.*;
import static dev.rendercore.engine.flywheel.FlywheelInstancingKeySnapshotPolicy.Rejection.*;
import static dev.rendercore.engine.flywheel.FlywheelInstancingKeySnapshotPolicy.Role.*;


/** Table-driven checks for the dependency-free Flywheel instancing key policy. */
public final class FlywheelInstancingKeyPolicySmokeTest {
    private static final String DEFAULT_INSTANCE_SHADER = "flywheel:instance/transformed.vert";
    private static final String DEFAULT_VERTEX = "flywheel:material/default.vert";
    private static final String DEFAULT_FRAGMENT = "flywheel:material/default.frag";
    private static final String DEFAULT_LIGHT = "flywheel:light/smooth_when_embedded.glsl";

    private FlywheelInstancingKeyPolicySmokeTest() {
    }

    public static void main(String[] args) {
        expect(null, NULL_KEY, null);

        expect(snapshot(false, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, "OFF", false, false), MISSING_INSTANCE_TYPE, null);
        expect(snapshot(true, UNKNOWN, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, "OFF", false, false), UNKNOWN_CONTEXT, null);

        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, "OFF", false, false), NONE, BLOCK);
        expect(new FlywheelInstancingKeySnapshotPolicy.Snapshot(
                true, false, DEFAULT_INSTANCE_SHADER, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT,
                DEFAULT_LIGHT, false, "OFF", false, false), UNSUPPORTED_INSTANCE_TYPE, null);
        expect(snapshotWithInstanceShader("flywheel:instance/posed.vert"), NONE, BLOCK);
        expect(snapshotWithInstanceShader("flywheel:instance/oriented.vert"), NONE, BLOCK);
        expect(snapshotWithInstanceShader("examplemod:instance/custom.vert"), UNSUPPORTED_INSTANCE_SHADER, null);
        expect(snapshotWithInstanceShader(null), MISSING_INSTANCE_SHADER, null);
        expect(snapshot(true, DEFAULT, "flywheel:example/custom.vert", "flywheel:example/custom.frag",
                DEFAULT_LIGHT, false, "OFF", false, false), NON_DEFAULT_MATERIAL_SHADERS, BLOCK);
        expect(snapshot(true, DEFAULT, null, null, DEFAULT_LIGHT,
                false, "OFF", false, false), MISSING_MATERIAL_SHADERS, BLOCK);
        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, "flywheel:light/custom.glsl",
                false, "OFF", false, false), NON_DEFAULT_LIGHT_SHADER, BLOCK);
        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, null,
                false, "OFF", false, false), MISSING_LIGHT_SHADER, BLOCK);

        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                true, "OFF", false, false), CUTOUT_UNSUPPORTED, BLOCK);
        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, "OFF", true), DEBUG_VARIANT_UNSUPPORTED, BLOCK);
        for (String mode : new String[]{"DEPTH_RANGE", "GENERATE_COEFFICIENTS", "EVALUATE"}) {
            expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                    false, mode, false, false), OIT_UNSUPPORTED, BLOCK);
        }
        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, "OFF", false, true), SHADOW_PASS_UNSUPPORTED, BLOCK);
        expect(snapshot(true, FlywheelInstancingKeySnapshotPolicy.Context.EMBEDDED,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT, false, "OFF", false, false),
                EMBEDDED_CONTEXT_UNSUPPORTED, FlywheelInstancingKeySnapshotPolicy.Role.EMBEDDED);
        expect(snapshot(true, FlywheelInstancingKeySnapshotPolicy.Context.CRUMBLING,
                DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT, false, "OFF", false, false),
                CRUMBLING_CONTEXT_UNSUPPORTED, FlywheelInstancingKeySnapshotPolicy.Role.CRUMBLING);
        expect(snapshot(true, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, null, false, false), UNKNOWN_OIT_MODE, BLOCK);
    }

    private static FlywheelInstancingKeySnapshotPolicy.Snapshot snapshot(
            boolean instanceType, FlywheelInstancingKeySnapshotPolicy.Context context,
            String vertex, String fragment, String light, boolean cutout,
            String oit, boolean debug) {
        return snapshot(instanceType, context, vertex, fragment, light, cutout, oit, debug, false);
    }

    private static FlywheelInstancingKeySnapshotPolicy.Snapshot snapshot(
            boolean instanceType, FlywheelInstancingKeySnapshotPolicy.Context context,
            String vertex, String fragment, String light, boolean cutout,
            String oit, boolean debug, boolean shadow) {
        return new FlywheelInstancingKeySnapshotPolicy.Snapshot(
                instanceType, instanceType, DEFAULT_INSTANCE_SHADER, context, vertex, fragment, light,
                shadow, oit, cutout, debug);
    }


    private static FlywheelInstancingKeySnapshotPolicy.Snapshot snapshotWithInstanceShader(String shader) {
        return new FlywheelInstancingKeySnapshotPolicy.Snapshot(
                true, true, shader, DEFAULT, DEFAULT_VERTEX, DEFAULT_FRAGMENT, DEFAULT_LIGHT,
                false, "OFF", false, false);
    }

    private static void expect(FlywheelInstancingKeySnapshotPolicy.Snapshot snapshot,
                               FlywheelInstancingKeySnapshotPolicy.Rejection expected,
                               FlywheelInstancingKeySnapshotPolicy.Role expectedRole) {
        var decision = FlywheelInstancingKeySnapshotPolicy.inspect(snapshot);
        require(decision.rejection() == expected,
                "expected rejection " + expected + " but got " + decision.rejection());
        require(decision.role() == expectedRole,
                "expected role " + expectedRole + " but got " + decision.role());
        require(decision.accepted() == (expected == NONE),
                "accepted flag must match rejection");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
