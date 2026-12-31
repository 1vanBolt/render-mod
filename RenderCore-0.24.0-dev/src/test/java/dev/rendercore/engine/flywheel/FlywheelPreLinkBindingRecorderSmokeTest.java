package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.backend.gl.shader.GlProgram;

import java.util.concurrent.atomic.AtomicBoolean;

/** Dependency-light checks for recording Flywheel's pre-link binding contract. */
public final class FlywheelPreLinkBindingRecorderSmokeTest {
    private FlywheelPreLinkBindingRecorderSmokeTest() {
    }

    public static void main(String[] args) {
        capturesAttributeAndFragmentOutputBindings();
        rejectsConflictingBindings();
        rejectsNonBindingOperationsWithoutTouchingGl();
        System.out.println("FlywheelPreLinkBindingRecorderSmokeTest: PASS");
    }

    private static void capturesAttributeAndFragmentOutputBindings() {
        FlywheelPreLinkBindingRecorder.Bindings bindings =
                FlywheelPreLinkBindingRecorder.capture(program -> {
                    program.bindAttribLocation("_flw_aPos", 0);
                    program.bindAttribLocation("_flw_aColor", 1);
                    program.bindAttribLocation("_flw_aTexCoord", 2);
                    program.bindAttribLocation("_flw_aOverlay", 3);
                    program.bindAttribLocation("_flw_aLight", 4);
                    program.bindAttribLocation("_flw_aNormal", 5);
                    program.bindFragDataLocation("_flw_outputColor", 0);
                    program.bindFragDataLocation("_flw_depthRange_out", 0);
                    program.bindFragDataLocation("_flw_coeffs0", 0);
                    program.bindFragDataLocation("_flw_coeffs1", 1);
                    program.bindFragDataLocation("_flw_coeffs2", 2);
                    program.bindFragDataLocation("_flw_coeffs3", 3);
                    program.bindFragDataLocation("_flw_accumulate", 0);
                });
        require(bindings.attributes().size() == 6, "all six Flywheel attributes are captured");
        require(bindings.fragmentOutputs().size() == 7, "all seven Flywheel fragment outputs are captured");
        require(bindings.attributes().get(5).name().equals("_flw_aNormal"), "attribute order is stable");
        require(bindings.fragmentOutputs().get(6).location() == 0, "last output binding is captured");
    }

    private static void rejectsConflictingBindings() {
        expect(IllegalArgumentException.class, () ->
                FlywheelPreLinkBindingRecorder.capture(program -> {
                    program.bindAttribLocation("_flw_aPos", 0);
                    program.bindAttribLocation("_flw_aPos", 2);
                }));
    }

    private static void rejectsNonBindingOperationsWithoutTouchingGl() {
        AtomicBoolean rejected = new AtomicBoolean();
        expect(UnsupportedOperationException.class, () ->
                FlywheelPreLinkBindingRecorder.capture(GlProgram::bind));
        rejected.set(true);
        require(rejected.get(), "unsupported callback operation is rejected");
    }

    private static void expect(Class<? extends Throwable> type, Runnable action) {
        try {
            action.run();
        } catch (Throwable failure) {
            if (type.isInstance(failure)) return;
            throw new AssertionError("Expected " + type.getSimpleName()
                    + " but got " + failure.getClass().getSimpleName(), failure);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
