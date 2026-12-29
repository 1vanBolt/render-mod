package dev.rendercore.telemetry;

public final class FrameLedgerSmokeTest {
    public static void main(String[] args) {
        FrameLedger ledger = new FrameLedger(16);
        ledger.recordFrameNanos(10_000_000L);
        ledger.recordFrameNanos(20_000_000L);
        ledger.recordFrameNanos(30_000_000L);

        FrameLedger.Snapshot snapshot = ledger.snapshot();
        require(snapshot.samples() == 3, "sample count");
        require(Math.abs(snapshot.currentMs() - 30.0) < 0.001, "current frame time");
        require(Math.abs(snapshot.averageMs() - 20.0) < 0.001, "average frame time");
        require(Math.abs(snapshot.recentAverageMs() - 20.0) < 0.001, "recent 60-frame average");
        require(Math.abs(snapshot.recentP95Ms() - 30.0) < 0.001, "recent 60-frame p95");
        require(Math.abs(snapshot.recentFps() - 50.0) < 0.001, "recent FPS");
        require(Math.abs(snapshot.windowSeconds() - 0.06) < 0.001, "rolling window duration");
        require(Math.abs(snapshot.p95Ms() - 30.0) < 0.001, "p95 frame time");
        require(Math.abs(snapshot.p99Ms() - 30.0) < 0.001, "p99 frame time");
        require(Math.abs(snapshot.onePercentLowFps() - (1000.0 / 30.0)) < 0.001, "1% low estimate");

        ledger.recordFrameNanos(0L);
        ledger.recordFrameNanos(3_000_000_000L);
        require(ledger.snapshot().samples() == 3, "invalid and suspend-gap samples are ignored");
        ledger.clear();
        require(ledger.snapshot().samples() == 0, "clear removes stale samples");

        FrameLedger rolling = new FrameLedger(100);
        for (int i = 0; i < 40; i++) rolling.recordFrameNanos(10_000_000L);
        for (int i = 0; i < 60; i++) rolling.recordFrameNanos(20_000_000L);
        FrameLedger.Snapshot rollingSnapshot = rolling.snapshot();
        require(Math.abs(rollingSnapshot.averageMs() - 16.0) < 0.001, "rolling 100-frame average");
        require(Math.abs(rollingSnapshot.recentAverageMs() - 20.0) < 0.001, "recent window excludes old slow/fast mix");
        require(Math.abs(rollingSnapshot.currentMs() - 20.0) < 0.001, "most recent frame retained after ring fill");
        require(Math.abs(rollingSnapshot.windowSeconds() - 1.6) < 0.001, "rolling duration is exposed");
        System.out.println("FrameLedgerSmokeTest passed");
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError("Failed: " + label);
    }
}
