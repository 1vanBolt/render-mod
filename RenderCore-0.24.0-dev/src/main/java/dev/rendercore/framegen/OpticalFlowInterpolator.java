package dev.rendercore.framegen;

import java.util.Objects;

/** Uses experimental block-matching optical flow, then motion-compensated interpolation. */
public final class OpticalFlowInterpolator implements FrameInterpolationAlgorithm {
    private final BlockMatchingOpticalFlowEstimator estimator;
    private final MotionVectorInterpolator motionInterpolator = new MotionVectorInterpolator();

    public OpticalFlowInterpolator() {
        this(new BlockMatchingOpticalFlowEstimator());
    }

    public OpticalFlowInterpolator(BlockMatchingOpticalFlowEstimator estimator) {
        this.estimator = Objects.requireNonNull(estimator, "estimator");
    }

    @Override
    public String id() {
        return "rendercore:optical_flow_block_matching";
    }

    @Override
    public Prepared prepare(FramePair frames) {
        // Estimate motion once per source-frame pair, not once for every generated intermediate.
        MotionVectorField estimated = estimator.estimate(frames);
        FramePair withMotion = frames.withMotionVectors(estimated);
        return position -> motionInterpolator.interpolate(withMotion, position);
    }

    @Override
    public int[] interpolate(FramePair frames, float position) {
        return prepare(frames).interpolate(position);
    }
}
