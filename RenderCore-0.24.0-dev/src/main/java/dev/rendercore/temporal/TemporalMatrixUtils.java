package dev.rendercore.temporal;

/** Dependency-free column-major matrix helpers for temporal reprojection. */
public final class TemporalMatrixUtils {
    private TemporalMatrixUtils() { }

    public record Bundle(float[] inverseCurrentViewProjection, float[] previousViewProjection) {
        public Bundle {
            inverseCurrentViewProjection = inverseCurrentViewProjection.clone();
            previousViewProjection = previousViewProjection.clone();
        }
        @Override public float[] inverseCurrentViewProjection() { return inverseCurrentViewProjection.clone(); }
        @Override public float[] previousViewProjection() { return previousViewProjection.clone(); }
    }

    /**
     * Builds inverse(Pcurrent * Vcurrent) and Pprevious * Vprevious.
     * Matrices supplied by JOML's Matrix4f.get(float[]) are column-major.
     */
    public static Bundle build(TemporalFrameTracker.Snapshot snapshot) {
        if (snapshot == null || !snapshot.metadataHistoryValid()) return null;
        return buildMatrices(snapshot);
    }

    /**
     * Builds vectors for the diagnostic overlay across a projection-only reset (for
     * example sprint FOV). The resulting mapping is intentionally diagnostic-only:
     * temporal color blending must continue to reject this frame pair.
     */
    public static Bundle buildForDebug(TemporalFrameTracker.Snapshot snapshot) {
        if (snapshot == null) return null;
        if (!snapshot.metadataHistoryValid()) {
            if (!"projection changed".equals(snapshot.resetReason())
                    || snapshot.current() == null || snapshot.previous() == null) return null;
            TemporalFrameTracker.FrameSample current = snapshot.current();
            TemporalFrameTracker.FrameSample previous = snapshot.previous();
            long delta = current.timestampNanos() - previous.timestampNanos();
            if (current.width() != previous.width() || current.height() != previous.height()
                    || !current.dimension().equals(previous.dimension())
                    || delta <= 0L || delta > 500_000_000L) return null;
        }
        return buildMatrices(snapshot);
    }

    private static Bundle buildMatrices(TemporalFrameTracker.Snapshot snapshot) {
        if (snapshot.current() == null || snapshot.previous() == null) return null;
        float[] currentView = snapshot.current().modelViewMatrix();
        float[] currentProjection = snapshot.current().projectionMatrix();
        float[] previousView = snapshot.previous().modelViewMatrix();
        float[] previousProjection = snapshot.previous().projectionMatrix();
        if (!valid(currentView) || !valid(currentProjection) || !valid(previousView) || !valid(previousProjection)) return null;
        // The current resolve shader reconstructs clip Z from conventional OpenGL
        // depth [0..1]. Fail closed for reversed-Z or custom non-perspective layouts.
        if (!usesConventionalOpenGlDepth(currentProjection) || !usesConventionalOpenGlDepth(previousProjection)) return null;

        float[] currentViewProjection = multiply(currentProjection, currentView);
        float[] previousViewProjection = multiply(previousProjection, previousView);
        float[] inverseCurrent = invert(currentViewProjection);
        if (!valid(inverseCurrent) || !valid(previousViewProjection)) return null;
        return new Bundle(inverseCurrent, previousViewProjection);
    }

    public static float[] multiply(float[] left, float[] right) {
        if (left == null || right == null || left.length != 16 || right.length != 16) {
            throw new IllegalArgumentException("Expected two 4x4 matrices");
        }
        float[] out = new float[16];
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                double sum = 0.0;
                for (int k = 0; k < 4; k++) sum += left[k * 4 + row] * right[column * 4 + k];
                out[column * 4 + row] = (float) sum;
            }
        }
        return out;
    }

    /** Gauss-Jordan inverse. Input/output storage is column-major. */
    public static float[] invert(float[] matrix) {
        if (!valid(matrix)) return null;
        double[][] a = new double[4][8];
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) a[row][column] = matrix[column * 4 + row];
            a[row][row + 4] = 1.0;
        }
        for (int pivot = 0; pivot < 4; pivot++) {
            int best = pivot;
            for (int row = pivot + 1; row < 4; row++) {
                if (Math.abs(a[row][pivot]) > Math.abs(a[best][pivot])) best = row;
            }
            if (Math.abs(a[best][pivot]) < 1.0e-12) return null;
            double[] swap = a[pivot]; a[pivot] = a[best]; a[best] = swap;
            double divisor = a[pivot][pivot];
            for (int column = 0; column < 8; column++) a[pivot][column] /= divisor;
            for (int row = 0; row < 4; row++) {
                if (row == pivot) continue;
                double factor = a[row][pivot];
                for (int column = 0; column < 8; column++) a[row][column] -= factor * a[pivot][column];
            }
        }
        float[] inverse = new float[16];
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) inverse[column * 4 + row] = (float) a[row][column + 4];
        }
        return valid(inverse) ? inverse : null;
    }


    public static boolean usesConventionalOpenGlDepth(float[] projection) {
        return valid(projection) && projection[10] < -1.0e-6f && projection[14] < -1.0e-8f;
    }

    public static boolean valid(float[] matrix) {
        if (matrix == null || matrix.length != 16) return false;
        boolean nonZero = false;
        for (float value : matrix) {
            if (!Float.isFinite(value)) return false;
            if (Math.abs(value) > 1.0e-8f) nonZero = true;
        }
        return nonZero;
    }
}
