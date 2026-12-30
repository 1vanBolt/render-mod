package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.material.Material;

import java.util.ArrayList;
import java.util.List;
import java.lang.reflect.Proxy;

/** Verifies draw ordering, unavailable-program rejection, and finally cleanup. */
public final class IrisFlywheelDrawSubmissionSmokeTest {
    private IrisFlywheelDrawSubmissionSmokeTest() {
    }

    public static void main(String[] args) {
        Material material = (Material) Proxy.newProxyInstance(
                Material.class.getClassLoader(), new Class<?>[]{Material.class},
                (proxy, method, invocationArgs) -> null);
        verifySuccessfulOrder(material);
        verifyUnavailableProgramIsSkipped(material);
        verifyInvalidatedAfterBindIsSkipped(material);
        verifyClearRunsAfterCallbackFailure(material);
        verifyInvalidOffsetsAreRejected(material);
    }

    private static void verifySuccessfulOrder(Material material) {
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

    private static void verifyUnavailableProgramIsSkipped(Material material) {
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

    private static void verifyInvalidatedAfterBindIsSkipped(Material material) {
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

    private static void verifyClearRunsAfterCallbackFailure(Material material) {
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

    private static void verifyInvalidOffsetsAreRejected(Material material) {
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

    private static final class RecordingProgram implements IrisFlywheelDrawSubmission.Program {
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
        public void setAdditionUniform(Material material, int baseVertex, int baseInstance, boolean shadowPass) {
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
