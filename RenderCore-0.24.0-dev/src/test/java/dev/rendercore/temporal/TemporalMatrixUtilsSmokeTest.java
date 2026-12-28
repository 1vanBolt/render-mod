package dev.rendercore.temporal;

/** Dependency-free verification of temporal view-projection composition and inversion. */
public final class TemporalMatrixUtilsSmokeTest {
    private TemporalMatrixUtilsSmokeTest() { }

    public static void main(String[] args) {
        float[] identity = identity();
        float[] projection = conventionalProjection();
        float[] translatedView = identity();
        translatedView[12] = -1.0f;

        TemporalFrameTracker tracker = new TemporalFrameTracker();
        tracker.record(sample(1_000_000_000L, 0.0, identity, projection));
        tracker.record(sample(1_016_666_667L, 1.0, translatedView, projection));
        TemporalFrameTracker.Snapshot snapshot = tracker.snapshot();
        require(snapshot.metadataHistoryValid(), "two continuous camera samples should form history");

        TemporalMatrixUtils.Bundle matrices = TemporalMatrixUtils.build(snapshot);
        require(matrices != null, "valid matrices should produce reprojection transforms");
        float[] currentViewProjection = TemporalMatrixUtils.multiply(projection, translatedView);
        float[] identityCheck = TemporalMatrixUtils.multiply(currentViewProjection,
                matrices.inverseCurrentViewProjection());
        assertMatrixNear(identity(), identityCheck, 1.0e-5f, "current VP inverse");
        assertMatrixNear(projection, matrices.previousViewProjection(), 1.0e-5f, "previous VP");

        tracker.record(sample(1_033_333_334L, 40.0, identity, projection));
        require(!tracker.snapshot().metadataHistoryValid(), "teleport must invalidate temporal history");
        require(TemporalMatrixUtils.build(tracker.snapshot()) == null,
                "invalidated history must not produce reprojection matrices");

        float[] reversedDepthProjection = conventionalProjection();
        reversedDepthProjection[10] = 1.0002f;
        reversedDepthProjection[14] = 0.20002f;
        TemporalFrameTracker reversedTracker = new TemporalFrameTracker();
        reversedTracker.record(sample(2_000_000_000L, 0.0, identity, reversedDepthProjection));
        reversedTracker.record(sample(2_016_666_667L, 0.1, identity, reversedDepthProjection));
        require(TemporalMatrixUtils.build(reversedTracker.snapshot()) == null,
                "reversed-Z projection must fail closed instead of sampling depth incorrectly");
        require(TemporalMatrixUtils.invert(new float[16]) == null,
                "singular view-projection matrices must fail closed");
        System.out.println("TemporalMatrixUtilsSmokeTest: PASS");
    }

    private static TemporalFrameTracker.FrameSample sample(long time, double cameraX, float[] view, float[] projection) {
        return new TemporalFrameTracker.FrameSample(time, 1280, 720, "minecraft:overworld",
                cameraX, 64.0, 0.0, 0.0f, 0.0f, 1, 2, 0,
                TemporalFrameTracker.matrixHash(view), TemporalFrameTracker.matrixHash(projection),
                view, projection);
    }

    private static float[] conventionalProjection() {
        float[] matrix = new float[16];
        matrix[0] = matrix[5] = 1.0f;
        matrix[10] = -1.0002f;
        matrix[14] = -0.20002f;
        matrix[11] = -1.0f;
        return matrix;
    }

    private static float[] identity() {
        float[] matrix = new float[16];
        matrix[0] = matrix[5] = matrix[10] = matrix[15] = 1.0f;
        return matrix;
    }

    private static void assertMatrixNear(float[] expected, float[] actual, float tolerance, String label) {
        for (int i = 0; i < 16; i++) {
            if (Math.abs(expected[i] - actual[i]) > tolerance) {
                throw new AssertionError(label + " differs at " + i + ": expected=" + expected[i] + ", actual=" + actual[i]);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
