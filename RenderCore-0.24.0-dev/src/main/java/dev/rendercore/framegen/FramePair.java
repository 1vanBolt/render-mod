package dev.rendercore.framegen;

/** Two consecutive ARGB frames and optional previous-to-current motion vectors. */
public record FramePair(int width, int height, int[] previousArgb, int[] currentArgb,
                        MotionVectorField motionVectors) {
    public FramePair {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Frame dimensions must be positive");
        int pixelCount;
        try {
            pixelCount = Math.multiplyExact(width, height);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Frame dimensions are too large", exception);
        }
        if (previousArgb == null || currentArgb == null
                || previousArgb.length != pixelCount || currentArgb.length != pixelCount) {
            throw new IllegalArgumentException("Both frames must contain exactly width * height pixels");
        }
        if (motionVectors != null && (motionVectors.width() != width || motionVectors.height() != height)) {
            throw new IllegalArgumentException("Motion field dimensions must match the frames");
        }
    }

    public FramePair withMotionVectors(MotionVectorField field) {
        return new FramePair(width, height, previousArgb, currentArgb, field);
    }
}
