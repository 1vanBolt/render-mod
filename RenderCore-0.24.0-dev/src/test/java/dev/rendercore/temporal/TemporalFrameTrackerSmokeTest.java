package dev.rendercore.temporal;

/** Dependency-free temporal metadata tests; run with Gradle task temporalFrameTrackerSmokeTest. */
public final class TemporalFrameTrackerSmokeTest {
    private TemporalFrameTrackerSmokeTest() { }

    public static void main(String[] args) {
        // System.nanoTime() has an arbitrary origin and may legally be negative.
        TemporalFrameTracker negativeOriginTracker = new TemporalFrameTracker();
        negativeOriginTracker.record(frame(-2_000L, 1920, 1080, "minecraft:overworld", 0, 64, 0, 0, 0));
        negativeOriginTracker.record(frame(-1_000L, 1920, 1080, "minecraft:overworld", 0, 64, 0, 0, 0));
        require(negativeOriginTracker.snapshot().metadataHistoryValid(),
                "negative nanoTime origin must be accepted when timestamps are increasing");

        TemporalFrameTracker tracker = new TemporalFrameTracker();
        tracker.record(frame(1_000_000_000L, 1920, 1080, "minecraft:overworld", 0, 64, 0, 359, 0));
        require(tracker.snapshot().consecutiveFrames() == 1, "first frame must warm up history");
        tracker.record(frame(1_016_666_667L, 1920, 1080, "minecraft:overworld", 0.1, 64, 0, 1, 0));
        require(tracker.snapshot().metadataHistoryValid(), "second continuous frame must validate metadata history");
        require(tracker.snapshot().previous() != null, "previous frame matrices must be retained for reprojection");
        require(Math.abs(tracker.snapshot().yawDeltaDegrees() - 2.0f) < 0.001f, "yaw delta must wrap at 360 degrees");

        tracker.record(frame(1_033_333_334L, 1280, 720, "minecraft:overworld", 0.2, 64, 0, 2, 0));
        require(!tracker.snapshot().metadataHistoryValid(), "resize must invalidate history");
        require(tracker.snapshot().resetReason().contains("resized"), "resize reset reason must be clear");

        tracker.record(frameWithProjection(1_050_000_001L, 1280, 720, "minecraft:overworld", 0.3, 64, 0, 3, 0, 0x33L));
        require(tracker.snapshot().resetReason().contains("projection"),
                "structural projection changes must invalidate temporal history without a resize");

        float[] baseProjection = perspective(1.6f, 2.4f);
        float[] smoothFovProjection = perspective(1.632f, 2.448f);
        TemporalFrameTracker fovTracker = new TemporalFrameTracker();
        fovTracker.record(frameWithMatrix(2_100_000_000L, baseProjection));
        fovTracker.record(frameWithMatrix(2_116_666_667L, smoothFovProjection));
        require(fovTracker.snapshot().metadataHistoryValid(),
                "smooth proportional FOV changes must preserve reprojection history");
        require(fovTracker.snapshot().previous().projectionMatrix()[0] == baseProjection[0]
                        && fovTracker.snapshot().current().projectionMatrix()[0] == smoothFovProjection[0],
                "both projection matrices must remain available for FOV-aware reprojection");

        float[] abruptFovProjection = perspective(1.8f, 2.7f);
        fovTracker.record(frameWithMatrix(2_133_333_334L, abruptFovProjection));
        require(fovTracker.snapshot().resetReason().contains("projection"),
                "abrupt FOV changes must still invalidate temporal history");

        float[] mismatchedScale = perspective(1.65f, 2.448f);
        require(!TemporalFrameTracker.isSmoothFovTransition(baseProjection, mismatchedScale),
                "non-proportional X/Y focal changes must not be treated as ordinary FOV animation");

        float[] oppositeDirectionScale = perspective(1.632f, 2.352f);
        require(!TemporalFrameTracker.isSmoothFovTransition(baseProjection, oppositeDirectionScale),
                "opposite-direction X/Y focal changes must not be treated as ordinary FOV animation");

        tracker.record(frame(1_066_666_668L, 1280, 720, "minecraft:the_nether", 0.4, 64, 0, 4, 0));
        require(tracker.snapshot().resetReason().contains("dimension"), "dimension change must invalidate history");

        tracker.record(frame(1_600_000_002L, 1280, 720, "minecraft:the_nether", 0.5, 64, 0, 5, 0));
        require(tracker.snapshot().resetReason().contains("timing"), "large frame gap must invalidate history");

        tracker.record(frame(1_616_000_000L, 1280, 720, "minecraft:the_nether", 30, 64, 0, 6, 0));
        require(tracker.snapshot().resetReason().contains("camera cut"), "teleport must invalidate history");

        float[] matrix = new float[16];
        matrix[0] = 2.0f;
        TemporalFrameTracker.FrameSample immutable = frame(2_000_000_000L, 1280, 720, "minecraft:overworld", 0, 64, 0, 0, 0);
        float[] returnedMatrix = immutable.modelViewMatrix();
        returnedMatrix[0] = 99.0f;
        require(immutable.modelViewMatrix()[0] == 0.0f, "matrix arrays must be defensive copies");
        require(TemporalFrameTracker.matrixHash(matrix) == TemporalFrameTracker.matrixHash(matrix.clone()),
                "matrix hashing must be deterministic");
        float[] stableProjection = new float[16];
        stableProjection[0] = 1.0f;
        stableProjection[5] = 1.0f;
        float[] slightlyChangedProjection = stableProjection.clone();
        slightlyChangedProjection[0] = Math.nextUp(1.0f);
        String tinyDelta = TemporalFrameTracker.describeProjectionChange(stableProjection, slightlyChangedProjection);
        require(tinyDelta.contains("changed-elements=1") && tinyDelta.contains("changed-indices=[0]"),
                "projection diagnostics must identify a one-element ULP change");
        require(tinyDelta.contains("max-abs-delta=" + Float.toString(Math.nextUp(1.0f) - 1.0f)),
                "projection diagnostics must report the exact magnitude of a tiny change");
        String realChange = TemporalFrameTracker.describeProjectionChange(stableProjection, new float[16]);
        require(realChange.contains("changed-elements=2"),
                "projection diagnostics must count multiple changed elements");

        tracker.clear();
        require(tracker.snapshot().current() == null && tracker.snapshot().frameCount() == 0,
                "clear must reset all tracked state");
        System.out.println("TemporalFrameTrackerSmokeTest: PASS");
    }

    private static TemporalFrameTracker.FrameSample frame(long nanos, int width, int height, String dimension,
                                                           double x, double y, double z, float yaw, float pitch) {
        return new TemporalFrameTracker.FrameSample(nanos, width, height, dimension,
                x, y, z, yaw, pitch, 11, 12, 1, 0x11L, 0x22L,
                new float[16], new float[16]);
    }

    private static TemporalFrameTracker.FrameSample frameWithMatrix(long nanos, float[] projection) {
        return new TemporalFrameTracker.FrameSample(nanos, 1280, 720, "minecraft:overworld",
                0, 64, 0, 0, 0, 11, 12, 1, 0x11L,
                TemporalFrameTracker.matrixHash(projection), new float[16], projection);
    }

    private static float[] perspective(float xScale, float yScale) {
        float[] matrix = new float[16];
        matrix[0] = xScale;
        matrix[5] = yScale;
        matrix[10] = -1.002f;
        matrix[11] = -1.0f;
        matrix[14] = -0.2002f;
        return matrix;
    }

    private static TemporalFrameTracker.FrameSample frameWithProjection(long nanos, int width, int height, String dimension,
                                                                         double x, double y, double z, float yaw, float pitch,
                                                                         long projectionHash) {
        return new TemporalFrameTracker.FrameSample(nanos, width, height, dimension,
                x, y, z, yaw, pitch, 11, 12, 1, 0x11L, projectionHash,
                new float[16], new float[16]);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
