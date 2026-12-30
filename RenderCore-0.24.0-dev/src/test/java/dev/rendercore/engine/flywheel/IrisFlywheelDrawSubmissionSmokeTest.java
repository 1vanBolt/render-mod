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
        verifyShaderpackStateRestoredAfterMaterialSetup(material);
        verifyShaderpackStateRestoredWhenMaterialSetupFails(material);
        verifyUnavailableProgramIsSkipped(material);
        verifyInvalidatedAfterBindIsSkipped(material);
        verifyClearRunsAfterCallbackFailure(material);
        verifyCleanupFailureIsSuppressedOnPrimaryFailure(material);
        verifyCleanupFailurePropagatesWithoutPrimaryFailure(material);
        verifySelfSuppressionDoesNotMaskMaterialFailure(material);
        verifySelfSuppressionDoesNotMaskDrawFailure(material);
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

    private static void verifyShaderpackStateRestoredAfterMaterialSetup(Object material) {
        List<String> events = new ArrayList<>();
        RecordingProgram program = new RecordingProgram(events, true);
        boolean submitted = IrisFlywheelDrawSubmission.submit(
                program, material, 5, 2, false,
                () -> events.add("environment"),
                () -> events.add("material"),
                () -> events.add("restore-shaderpack-state"),
                () -> events.add("sampler"),
                () -> events.add("draw"));

        require(submitted, "available program with state restore should submit");
        require(events.equals(List.of("uniforms:5:2:false", "bind", "environment",
                        "material", "restore-shaderpack-state", "sampler", "draw", "clear")),
                "Iris-owned state must be restored between material and instance sampler setup: " + events);
    }

    private static void verifyShaderpackStateRestoredWhenMaterialSetupFails(Object material) {
        List<String> events = new ArrayList<>();
        RecordingProgram program = new RecordingProgram(events, true);
        RuntimeException materialFailure = new IllegalStateException("synthetic material failure");
        RuntimeException restoreFailure = new IllegalArgumentException("synthetic restore failure");
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 1, 1, false,
                    () -> events.add("environment"),
                    () -> {
                        events.add("material");
                        throw materialFailure;
                    },
                    () -> {
                        events.add("restore-shaderpack-state");
                        throw restoreFailure;
                    },
                    () -> events.add("sampler"),
                    () -> events.add("draw"));
            throw new AssertionError("material setup failure must propagate");
        } catch (IllegalStateException expected) {
            require(expected == materialFailure, "primary material exception must be preserved");
            require(expected.getSuppressed().length == 1
                            && expected.getSuppressed()[0] == restoreFailure,
                    "restore failure must be suppressed onto the primary material failure");
        }
        require(events.equals(List.of("uniforms:1:1:false", "bind", "environment",
                        "material", "restore-shaderpack-state", "clear")),
                "state restoration and cleanup must run after partial material setup failure: " + events);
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

    private static void verifyCleanupFailureIsSuppressedOnPrimaryFailure(Object material) {
        List<String> events = new ArrayList<>();
        RuntimeException drawFailure = new IllegalStateException("synthetic draw failure");
        RuntimeException clearFailure = new IllegalArgumentException("synthetic clear failure");
        RecordingProgram program = new RecordingProgram(events, true, false, clearFailure);
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 3, 1, false,
                    () -> events.add("environment"),
                    () -> events.add("material"),
                    () -> events.add("restore-shaderpack-state"),
                    () -> events.add("sampler"),
                    () -> {
                        events.add("draw");
                        throw drawFailure;
                    });
            throw new AssertionError("draw failure must propagate");
        } catch (IllegalStateException expected) {
            require(expected == drawFailure, "primary draw exception must be preserved");
            require(expected.getSuppressed().length == 1
                            && expected.getSuppressed()[0] == clearFailure,
                    "cleanup failure must be suppressed onto the primary draw exception");
        }
        require(events.get(events.size() - 1).equals("clear"),
                "cleanup must still be attempted after draw failure: " + events);
    }

    private static void verifyCleanupFailurePropagatesWithoutPrimaryFailure(Object material) {
        List<String> events = new ArrayList<>();
        RuntimeException clearFailure = new IllegalArgumentException("synthetic cleanup-only failure");
        RecordingProgram program = new RecordingProgram(events, true, false, clearFailure);
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 3, 1, false,
                    () -> events.add("environment"),
                    () -> events.add("material"),
                    () -> events.add("restore-shaderpack-state"),
                    () -> events.add("sampler"),
                    () -> events.add("draw"));
            throw new AssertionError("cleanup-only failure must propagate");
        } catch (IllegalArgumentException expected) {
            require(expected == clearFailure, "cleanup-only exception must be propagated unchanged");
        }
        require(events.get(events.size() - 1).equals("clear"),
                "cleanup must be attempted after successful draw: " + events);
    }

    private static void verifySelfSuppressionDoesNotMaskMaterialFailure(Object material) {
        List<String> events = new ArrayList<>();
        RuntimeException sharedFailure = new IllegalStateException("shared material/restore failure");
        RecordingProgram program = new RecordingProgram(events, true);
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 1, 1, false,
                    () -> events.add("environment"),
                    () -> { events.add("material"); throw sharedFailure; },
                    () -> { events.add("restore-shaderpack-state"); throw sharedFailure; },
                    () -> events.add("sampler"),
                    () -> events.add("draw"));
            throw new AssertionError("material failure must propagate");
        } catch (IllegalStateException expected) {
            require(expected == sharedFailure, "self-suppression must not replace the material exception");
            require(expected.getSuppressed().length == 0,
                    "same exception object must not be added as its own suppressed exception");
        }
        require(events.get(events.size() - 1).equals("clear"),
                "Iris cleanup must still run after self-suppression case");
    }

    private static void verifySelfSuppressionDoesNotMaskDrawFailure(Object material) {
        List<String> events = new ArrayList<>();
        RuntimeException sharedFailure = new IllegalStateException("shared draw/cleanup failure");
        RecordingProgram program = new RecordingProgram(events, true, false, sharedFailure);
        try {
            IrisFlywheelDrawSubmission.submit(
                    program, material, 1, 1, false,
                    () -> events.add("environment"),
                    () -> events.add("material"),
                    () -> events.add("restore-shaderpack-state"),
                    () -> events.add("sampler"),
                    () -> { events.add("draw"); throw sharedFailure; });
            throw new AssertionError("draw failure must propagate");
        } catch (IllegalStateException expected) {
            require(expected == sharedFailure, "self-suppression must not replace the draw exception");
            require(expected.getSuppressed().length == 0,
                    "same exception object must not be added as its own suppressed exception");
        }
        require(events.get(events.size() - 1).equals("clear"),
                "Iris cleanup must still run after draw/cleanup self-suppression case");
    }

    private static void verifyInvalidOffsetsAreRejected(Object material) {
        RecordingProgram program = new RecordingProgram(new ArrayList<>(), true);
        try {
            IrisFlywheelDrawSubmission.submit(program, material, -1, 0, false,
                    () -> { }, () -> { }, () -> { }, () -> { });
            throw new AssertionError("negative base vertex must be rejected");
        } catch (IllegalArgumentException expected) {
            require(program.events.equals(List.of("clear")),
                    "wrapper must clear when per-draw setup rejects offsets: " + program.events);
        }
    }

    private static final class RecordingProgram implements IrisFlywheelDrawSubmission.Program<Object> {
        private final List<String> events;
        private boolean available;
        private final boolean invalidateOnBind;
        private final RuntimeException clearFailure;

        private RecordingProgram(List<String> events, boolean available) {
            this(events, available, false, null);
        }

        private RecordingProgram(List<String> events, boolean available, boolean invalidateOnBind) {
            this(events, available, invalidateOnBind, null);
        }

        private RecordingProgram(List<String> events, boolean available,
                                 boolean invalidateOnBind, RuntimeException clearFailure) {
            this.events = events;
            this.available = available;
            this.invalidateOnBind = invalidateOnBind;
            this.clearFailure = clearFailure;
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
            if (clearFailure != null) throw clearFailure;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
