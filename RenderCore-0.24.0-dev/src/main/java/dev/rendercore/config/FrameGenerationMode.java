package dev.rendercore.config;

public enum FrameGenerationMode {
    OFF(1),
    X2(2),
    X3(3),
    X4(4),
    X5(5),
    X6(6);

    private final int multiplier;

    FrameGenerationMode(int multiplier) {
        this.multiplier = multiplier;
    }

    public int multiplier() {
        return multiplier;
    }
}
