package dev.rendercore.framegen;

/**
 * Experimental CPU block-matching optical-flow estimator.
 * It is intentionally a small independent prototype, not a real-time GPU implementation.
 */
public final class BlockMatchingOpticalFlowEstimator {
    private final int blockSize;
    private final int searchRadius;
    private final int sampleStride;

    public BlockMatchingOpticalFlowEstimator() {
        this(12, 4, 2);
    }

    public BlockMatchingOpticalFlowEstimator(int blockSize, int searchRadius, int sampleStride) {
        if (blockSize < 4 || searchRadius < 0 || sampleStride < 1) {
            throw new IllegalArgumentException("Invalid block-matching parameters");
        }
        this.blockSize = blockSize;
        this.searchRadius = searchRadius;
        this.sampleStride = sampleStride;
    }

    public MotionVectorField estimate(FramePair frames) {
        int width = frames.width();
        int height = frames.height();
        int columns = (width + blockSize - 1) / blockSize;
        int rows = (height + blockSize - 1) / blockSize;
        float[] gridX = new float[columns * rows];
        float[] gridY = new float[columns * rows];
        int[] previous = frames.previousArgb();
        int[] current = frames.currentArgb();

        for (int blockY = 0; blockY < rows; blockY++) {
            int y0 = blockY * blockSize;
            int y1 = Math.min(height, y0 + blockSize);
            for (int blockX = 0; blockX < columns; blockX++) {
                int x0 = blockX * blockSize;
                int x1 = Math.min(width, x0 + blockSize);
                Motion best = findBestMotion(previous, current, width, height, x0, y0, x1, y1);
                int gridIndex = blockY * columns + blockX;
                gridX[gridIndex] = best.dx;
                gridY[gridIndex] = best.dy;
            }
        }

        float[] denseX = new float[width * height];
        float[] denseY = new float[width * height];
        for (int y = 0; y < height; y++) {
            float gy = clamp((y + 0.5f) / blockSize - 0.5f, 0.0f, rows - 1.0f);
            int gy0 = (int) Math.floor(gy);
            int gy1 = Math.min(rows - 1, gy0 + 1);
            float fy = gy - gy0;
            for (int x = 0; x < width; x++) {
                float gx = clamp((x + 0.5f) / blockSize - 0.5f, 0.0f, columns - 1.0f);
                int gx0 = (int) Math.floor(gx);
                int gx1 = Math.min(columns - 1, gx0 + 1);
                float fx = gx - gx0;
                int index = y * width + x;
                denseX[index] = interpolateGrid(gridX, columns, gx0, gx1, gy0, gy1, fx, fy);
                denseY[index] = interpolateGrid(gridY, columns, gx0, gx1, gy0, gy1, fx, fy);
            }
        }
        return new MotionVectorField(width, height, denseX, denseY);
    }

    private Motion findBestMotion(int[] previous, int[] current, int width, int height,
                                  int x0, int y0, int x1, int y1) {
        long bestCost = Long.MAX_VALUE;
        int bestMagnitude = Integer.MAX_VALUE;
        int bestDx = 0;
        int bestDy = 0;

        for (int dy = -searchRadius; dy <= searchRadius; dy++) {
            for (int dx = -searchRadius; dx <= searchRadius; dx++) {
                long cost = 0;
                for (int y = y0; y < y1; y += sampleStride) {
                    for (int x = x0; x < x1; x += sampleStride) {
                        int targetX = x + dx;
                        int targetY = y + dy;
                        if (targetX < 0 || targetX >= width || targetY < 0 || targetY >= height) {
                            cost += 255;
                        } else {
                            int a = luminance(previous[y * width + x]);
                            int b = luminance(current[targetY * width + targetX]);
                            cost += Math.abs(a - b);
                        }
                    }
                }
                int magnitude = Math.abs(dx) + Math.abs(dy);
                if (cost < bestCost || (cost == bestCost && magnitude < bestMagnitude)) {
                    bestCost = cost;
                    bestMagnitude = magnitude;
                    bestDx = dx;
                    bestDy = dy;
                }
            }
        }
        return new Motion(bestDx, bestDy);
    }

    private static int luminance(int argb) {
        int red = (argb >>> 16) & 0xFF;
        int green = (argb >>> 8) & 0xFF;
        int blue = argb & 0xFF;
        return (red * 77 + green * 150 + blue * 29) >>> 8;
    }

    private static float interpolateGrid(float[] grid, int columns, int x0, int x1,
                                         int y0, int y1, float fx, float fy) {
        float top = grid[y0 * columns + x0] * (1.0f - fx) + grid[y0 * columns + x1] * fx;
        float bottom = grid[y1 * columns + x0] * (1.0f - fx) + grid[y1 * columns + x1] * fx;
        return top * (1.0f - fy) + bottom * fy;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private record Motion(int dx, int dy) { }
}
