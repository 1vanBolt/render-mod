package dev.rendercore.temporal;

import java.util.Objects;

/**
 * Dependency-free temporal metadata tracker. It deliberately does not claim that
 * a texture handle is a preserved history image or that camera motion equals
 * per-object motion vectors.
 */
public final class TemporalFrameTracker {
    private static final long MAX_FRAME_GAP_NANOS = 500_000_000L;
    private static final double CAMERA_CUT_DISTANCE = 12.0;
    private static final float CAMERA_CUT_ANGLE = 55.0f;

    public record FrameSample(
            long timestampNanos,
            int width,
            int height,
            String dimension,
            double cameraX,
            double cameraY,
            double cameraZ,
            float yaw,
            float pitch,
            int colorTextureId,
            int depthTextureId,
            int renderTick,
            long modelViewHash,
            long projectionHash,
            float[] modelViewMatrix,
            float[] projectionMatrix) {
        public FrameSample {
            if (width <= 0 || height <= 0) throw new IllegalArgumentException("Frame dimensions must be positive");
            dimension = Objects.requireNonNullElse(dimension, "unknown");
            if (!Double.isFinite(cameraX) || !Double.isFinite(cameraY) || !Double.isFinite(cameraZ)
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
                throw new IllegalArgumentException("Camera state must be finite");
            }
            modelViewMatrix = copyMatrix(modelViewMatrix);
            projectionMatrix = copyMatrix(projectionMatrix);
        }

        @Override public float[] modelViewMatrix() { return modelViewMatrix.clone(); }
        @Override public float[] projectionMatrix() { return projectionMatrix.clone(); }

        private static float[] copyMatrix(float[] values) {
            if (values == null || values.length != 16) return new float[16];
            float[] copy = values.clone();
            for (float value : copy) {
                if (!Float.isFinite(value)) return new float[16];
            }
            return copy;
        }
    }

    public record Snapshot(
            long frameCount,
            long historyResetCount,
            int consecutiveFrames,
            boolean metadataHistoryValid,
            double frameIntervalMs,
            double cameraDeltaBlocks,
            float yawDeltaDegrees,
            float pitchDeltaDegrees,
            String resetReason,
            FrameSample previous,
            FrameSample current) {
    }

    private FrameSample previous;
    private FrameSample current;
    private long frameCount;
    private long historyResetCount;
    private int consecutiveFrames;
    private String resetReason = "waiting for first world frame";
    private double frameIntervalMs;
    private double cameraDeltaBlocks;
    private float yawDeltaDegrees;
    private float pitchDeltaDegrees;

    public synchronized Snapshot record(FrameSample next) {
        Objects.requireNonNull(next, "next");
        frameCount++;
        String reset = validateTransition(current, next);
        if (current == null || reset != null) {
            if (current != null) historyResetCount++;
            consecutiveFrames = 1;
            resetReason = current == null ? "warming up: waiting for second frame" : reset;
            frameIntervalMs = 0.0;
            cameraDeltaBlocks = 0.0;
            yawDeltaDegrees = 0.0f;
            pitchDeltaDegrees = 0.0f;
        } else {
            consecutiveFrames++;
            resetReason = "continuous";
            frameIntervalMs = (next.timestampNanos() - current.timestampNanos()) / 1_000_000.0;
            cameraDeltaBlocks = distance(current, next);
            yawDeltaDegrees = angleDelta(current.yaw(), next.yaw());
            pitchDeltaDegrees = next.pitch() - current.pitch();
        }
        previous = current;
        current = next;
        return snapshot();
    }

    private static String validateTransition(FrameSample old, FrameSample next) {
        if (old == null) return null;
        if (old.width() != next.width() || old.height() != next.height()) return "render target resized";
        if (!old.dimension().equals(next.dimension())) return "dimension changed";
        // Projection changes invalidate the reprojection mapping even when the
        // framebuffer dimensions stay identical (FOV, zoom, projection mode,
        // shader-pack camera changes, etc.). Never blend history across them.
        if (old.projectionHash() != next.projectionHash()
                && !isSmoothFovTransition(old.projectionMatrix(), next.projectionMatrix())) {
            return "projection changed | " + describeProjectionChange(
                    old.projectionMatrix(), next.projectionMatrix());
        }
        long delta = next.timestampNanos() - old.timestampNanos();
        if (delta <= 0L || delta > MAX_FRAME_GAP_NANOS) return "frame timing discontinuity";
        double translation = distance(old, next);
        float yaw = angleDelta(old.yaw(), next.yaw());
        float pitch = Math.abs(next.pitch() - old.pitch());
        if (translation > CAMERA_CUT_DISTANCE || yaw > CAMERA_CUT_ANGLE || pitch > CAMERA_CUT_ANGLE) {
            return "camera cut / teleport";
        }
        return null;
    }

    /**
     * Allows a small, smooth focal-scale change through the history tracker.
     * The temporal resolver already uses both frames' projection matrices, so
     * it can account for ordinary FOV animation without discarding valid history.
     * Structural projection changes and abrupt zoom/FOV jumps still reset history.
     */
    static boolean isSmoothFovTransition(float[] previous, float[] current) {
        if (previous == null || current == null || previous.length != 16 || current.length != 16) return false;
        for (int i = 0; i < 16; i++) {
            if (i == 0 || i == 5) continue;
            if (Float.floatToIntBits(previous[i]) != Float.floatToIntBits(current[i])) return false;
        }
        float oldX = previous[0];
        float oldY = previous[5];
        float newX = current[0];
        float newY = current[5];
        if (!Float.isFinite(oldX) || !Float.isFinite(oldY) || !Float.isFinite(newX) || !Float.isFinite(newY)
                || Math.abs(oldX) < 1.0e-6f || Math.abs(oldY) < 1.0e-6f
                || Math.signum(oldX) != Math.signum(newX) || Math.signum(oldY) != Math.signum(newY)) {
            return false;
        }
        float relativeX = (newX - oldX) / Math.abs(oldX);
        float relativeY = (newY - oldY) / Math.abs(oldY);
        return Math.abs(relativeX) <= 0.05f && Math.abs(relativeY) <= 0.05f
                && Math.abs(relativeX - relativeY) <= 0.01f;
    }

    /** Reports the magnitude and positions of exact-bit projection changes without changing reset policy. */
    static String describeProjectionChange(float[] previous, float[] current) {
        if (previous == null || current == null || previous.length != 16 || current.length != 16) {
            return "matrix-delta=unavailable";
        }
        int changed = 0;
        float maxAbsDelta = 0.0f;
        StringBuilder indices = new StringBuilder("[");
        for (int i = 0; i < 16; i++) {
            if (Float.floatToIntBits(previous[i]) == Float.floatToIntBits(current[i])) continue;
            changed++;
            maxAbsDelta = Math.max(maxAbsDelta, Math.abs(current[i] - previous[i]));
            if (changed <= 8) {
                if (indices.length() > 1) indices.append(',');
                indices.append(i);
            }
        }
        if (changed > 8) indices.append(",...");
        indices.append(']');
        return "changed-elements=" + changed + " | max-abs-delta=" + Float.toString(maxAbsDelta)
                + " | changed-indices=" + indices;
    }

    private static double distance(FrameSample a, FrameSample b) {
        double dx = b.cameraX() - a.cameraX();
        double dy = b.cameraY() - a.cameraY();
        double dz = b.cameraZ() - a.cameraZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float angleDelta(float a, float b) {
        float delta = Math.abs((b - a) % 360.0f);
        return delta > 180.0f ? 360.0f - delta : delta;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(frameCount, historyResetCount, consecutiveFrames,
                current != null && previous != null && consecutiveFrames >= 2,
                frameIntervalMs, cameraDeltaBlocks, yawDeltaDegrees, pitchDeltaDegrees,
                resetReason, previous, current);
    }

    public synchronized void clear() {
        previous = null;
        current = null;
        frameCount = 0L;
        historyResetCount = 0L;
        consecutiveFrames = 0;
        resetReason = "monitor disabled";
        frameIntervalMs = 0.0;
        cameraDeltaBlocks = 0.0;
        yawDeltaDegrees = 0.0f;
        pitchDeltaDegrees = 0.0f;
    }

    public static long matrixHash(float[] values) {
        if (values == null) return 0L;
        long hash = 0xcbf29ce484222325L;
        for (float value : values) {
            hash ^= Float.floatToIntBits(value);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
