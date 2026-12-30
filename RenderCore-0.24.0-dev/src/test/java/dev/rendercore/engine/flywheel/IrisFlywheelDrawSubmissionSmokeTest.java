package dev.rendercore.engine.flywheel;


import java.util.ArrayList;
import java.util.List;

/** Verifies draw ordering, unavailable-program rejection, and finally cleanup. */
public final class IrisFlywheelDrawSubmissionSmokeTest {
    private IrisFlywheelDrawSubmissionSmokeTest() {
    }

    public static void main(String[] args) {
        Object material = new Object();
        verifySuccessfulOrder(material);
        verifyUnavailableProgramIsSkipped(material);
        verifyInvalidatedAfterBindIsSkipped(material);
        verifyClearRunsAfterCallbackFailure(material);
        verifyDrawFailureRemainsPrimaryWhenClearFails(material);
        verifyInvalidOffsetsAreRejected(material);
    }

    private static void verifySuccessfulOrder(Object material) {
        List<String> events = new ArrayList<>();
        RecordingProgram program = new RecordingProgram(events, true);
        boolean submitted = IrisFlywheelDrawSubmission.submit(
                program, material, 17, 3, true,
                () -> events.add("environment"),
                () -> events.add("material"),
                () -> events.add("sampler"),
                () -> events.add("draw"));

        require(submitted, "available program should submit");
        require(events.equals(List.of("uniforms:17:3:true", "bind", "environment",
                "material", "sampler", "draw", "clear")),
                "unexpected draw order: " + events);
    }

    private static void verifyUnavailableProgramIsSkipped(Object material) {
        List<String> events = new ArrayList<>();
        RecordingProgram program = new RecordingProgram(events, false);
        boolean submitted = IrisFlywheelDrawSubmission.submit(
                program, material, 0, 0, false,
                () -> events.add("environment"),
                () -> events.add("material"),
                () -> events.add("sampler"),
                () -> events.add("draw"));

        require(!submitted, "unavailable program must be skipped");
        require(events.isEmpty(), "unavailable program must not touch GL-facing callbacks: " + events);
    }

    private static void verifyInvalidatedAfterBindIsSkipped(Object material) {
        List<String> events = new ArrayList<>();
        RecordingProgram program = new RecordingProgram(events, true, true);
        boolean submitted = IrisFlywheelDrawSubmission.submit(
                program, material, 4, 2, false,
                () -> events.add("environment"),
                () -> events.add("material"),
                () -> events.add("sampler"),
                () -> events.add("draw"));

        require(!submitted, "program invalidated during bind must not submit");
        require(events.equals(List.of("uniforms:4:2:false", "bind", "clear")),
                "invalidated wrapper must skip all later callbacks and clear: " + events);
    }

    private static void verifyClearRunsAfterCallbackFailure(Object material) {
        List<String> events = new ArrayList<>();
        RecordingProgram program = new RecordingProgram(events, true);
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 2, 1, false,
                    () -> events.add("environment"),
                    () -> events.add("material"),
                    () -> events.add("sampler"),
                    () -> {
                        events.add("draw");
                        throw new IllegalStateException("synthetic draw failure");
                    });
            throw new AssertionError("draw failure must propagate");
        } catch (IllegalStateException expected) {
            require("synthetic draw failure".equals(expected.getMessage()),
                    "unexpected exception: " + expected);
        }
        require(events.get(events.size() - 1).equals("clear"),
                "program clear must run after draw failure: " + events);
    }

    private static void verifyDrawFailureRemainsPrimaryWhenClearFails(Object material) {
        List<String> events = new ArrayList<>();
        IllegalStateException drawFailure = new IllegalStateException("draw failed");
        IllegalArgumentException clearFailure = new IllegalArgumentException("clear failed");
        RecordingProgram program = new RecordingProgram(events, true) {
            @Override
            public void clear() {
                events.add("clear");
                throw clearFailure;
            }
        };

        RuntimeException observed = null;
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 1, 0, false,
                    () -> events.add("environment"),
                    () -> events.add("material"),
                    () -> events.add("sampler"),
                    () -> {
                        events.add("draw");
                        throw drawFailure;
                    });
        } catch (RuntimeException exception) {
            observed = exception;
        }

        require(observed == drawFailure, "draw failure must remain primary");
        require(observed.getSuppressed().length == 1
                        && observed.getSuppressed()[0] == clearFailure,
                "clear failure must be retained as suppressed");
        require(events.get(events.size() - 1).equals("clear"),
                "clear must still be attempted after draw failure");
    }

    private static void verifyInvalidOffsetsAreRejected(Object material) {
        RecordingProgram program = new RecordingProgram(new ArrayList<>(), true);
        try {
            IrisFlywheelDrawSubmission.submit(program, material, -1, 0, false,
                    () -> { }, () -> { }, () -> { }, () -> { });
            throw new AssertionError("negative base vertex must be rejected");
        } catch (IllegalArgumentException expected) {
            require(program.events.isEmpty(),
                    "wrapper must not clear Iris when validation fails before bind: " + program.events);
        }
    }

    private static class RecordingProgram implements IrisFlywheelDrawSubmission.Program<Object> {
        private final List<String> events;
        private boolean available;
        private final boolean invalidateOnBind;

        private RecordingProgram(List<String> events, boolean available) {
            this(events, available, false);
        }

        private RecordingProgram(List<String> events, boolean available, boolean invalidateOnBind) {
            this.events = events;
            this.available = available;
            this.invalidateOnBind = invalidateOnBind;
        }

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public void setAdditionUniform(Object material, int baseVertex, int baseInstance, boolean shadowPass) {
            if (baseVertex < 0 || baseInstance < 0) {
                throw new IllegalArgumentException("negative base offset");
            }
            events.add("uniforms:" + baseVertex + ":" + baseInstance + ":" + shadowPass);
        }

        @Override
        public void bind() {
            events.add("bind");
            if (invalidateOnBind) available = false;
        }

        @Override
        public void clear() {
            events.add("clear");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
