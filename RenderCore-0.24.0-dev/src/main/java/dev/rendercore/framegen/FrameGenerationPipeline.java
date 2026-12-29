package dev.rendercore.framegen;

import dev.rendercore.config.FrameGenerationMethod;
import dev.rendercore.config.FrameGenerationMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Standalone interpolation pipeline. It can create intermediate image buffers,
 * but it is not wired into Minecraft's swapchain/presentation path yet.
 */
public final class FrameGenerationPipeline {
    private final FrameInterpolationAlgorithm algorithm;

    public FrameGenerationPipeline(FrameInterpolationAlgorithm algorithm) {
        this.algorithm = Objects.requireNonNull(algorithm, "algorithm");
    }

    public FrameGenerationPipeline(FrameGenerationMethod method) {
        this(FrameInterpolationAlgorithms.create(method));
    }

    /**
     * Generates multiplier - 1 intermediate frames between two input frames.
     * Supported multipliers are 2x through 6x.
     */
    public List<int[]> generate(int[] previousArgb, int[] currentArgb, int width, int height,
                                int multiplier, MotionVectorField motionVectors) {
        if (multiplier < 2 || multiplier > 6) {
            throw new IllegalArgumentException("Multiplier must be between 2 and 6");
        }
        FramePair frames = new FramePair(width, height, previousArgb, currentArgb, motionVectors);
        FrameInterpolationAlgorithm.Prepared prepared = algorithm.prepare(frames);
        List<int[]> generated = new ArrayList<>(multiplier - 1);
        for (int step = 1; step < multiplier; step++) {
            float position = step / (float) multiplier;
            generated.add(prepared.interpolate(position));
        }
        return List.copyOf(generated);
    }

    public List<int[]> generate(int[] previousArgb, int[] currentArgb, int width, int height, int multiplier) {
        return generate(previousArgb, currentArgb, width, height, multiplier, null);
    }

    public List<int[]> generate(int[] previousArgb, int[] currentArgb, int width, int height,
                                FrameGenerationMode mode, MotionVectorField motionVectors) {
        Objects.requireNonNull(mode, "mode");
        if (mode == FrameGenerationMode.OFF) return List.of();
        return generate(previousArgb, currentArgb, width, height, mode.multiplier(), motionVectors);
    }

    public List<int[]> generate(int[] previousArgb, int[] currentArgb, int width, int height,
                                FrameGenerationMode mode) {
        return generate(previousArgb, currentArgb, width, height, mode, null);
    }

    public String algorithmId() {
        return algorithm.id();
    }
}
