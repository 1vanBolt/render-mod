package dev.rendercore.framegen;

/** Dense per-pixel motion field. Vectors are pixel displacement from the previous frame to the current frame. */
public final class MotionVectorField {
    private final int width;
    private final int height;
    private final float[] xDisplacement;
    private final float[] yDisplacement;

    public MotionVectorField(int width, int height, float[] xDisplacement, float[] yDisplacement) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Motion-field dimensions must be positive");
        final int count;
        try {
            count = Math.multiplyExact(width, height);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Motion-field dimensions are too large", exception);
        }
        if (xDisplacement == null || yDisplacement == null
                || xDisplacement.length != count || yDisplacement.length != count) {
            throw new IllegalArgumentException("Motion arrays must contain exactly width * height values");
        }
        for (int i = 0; i < count; i++) {
            if (!Float.isFinite(xDisplacement[i]) || !Float.isFinite(yDisplacement[i])) {
                throw new IllegalArgumentException("Motion vectors must be finite");
            }
        }
        this.width = width;
        this.height = height;
        this.xDisplacement = xDisplacement.clone();
        this.yDisplacement = yDisplacement.clone();
    }

    public int width() { return width; }
    public int height() { return height; }
    public float xAt(int index) { return xDisplacement[index]; }
    public float yAt(int index) { return yDisplacement[index]; }
}
