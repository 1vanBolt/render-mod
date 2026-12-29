package dev.rendercore.telemetry;

/** Dependency-free smoke test for the render-thread stall sample formatter. */
public final class RenderThreadStallSamplerSmokeTest {
    private RenderThreadStallSamplerSmokeTest() {
    }

    public static void main(String[] args) {
        String sample = RenderThreadStallSampler.formatSample(Thread.currentThread(), 1_250_000_000L, 3);
        require(sample.contains("RenderThreadStallSample"), "sample marker missing");
        require(sample.contains("stalled=1250.0ms"), "stall duration missing");
        require(sample.contains("sample=3/24"), "sample index/cap missing");
        require(sample.contains("thread=main"), "thread name missing");
        require(sample.contains(" at "), "stack trace missing");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}