package dev.rendercore.client;

import dev.rendercore.config.OverlayAnchor;

/** Pure layout helper so anchor and offset behavior can be tested without Minecraft. */
public final class OverlayLayout {
    private static final int SAFE_MARGIN = 8;

    private OverlayLayout() {
    }

    public static Position compute(int screenWidth, int screenHeight, int boxWidth, int boxHeight,
                                   OverlayAnchor anchor, int offsetX, int offsetY) {
        int maxX = Math.max(SAFE_MARGIN, screenWidth - boxWidth - SAFE_MARGIN);
        int maxY = Math.max(SAFE_MARGIN, screenHeight - boxHeight - SAFE_MARGIN);
        int baseX = switch (anchor) {
            case TOP_CENTER, CENTER, BOTTOM_CENTER -> (screenWidth - boxWidth) / 2;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> screenWidth - boxWidth - SAFE_MARGIN;
            default -> SAFE_MARGIN;
        };
        int baseY = switch (anchor) {
            case MIDDLE_LEFT, CENTER, MIDDLE_RIGHT -> (screenHeight - boxHeight) / 2;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> screenHeight - boxHeight - SAFE_MARGIN;
            default -> SAFE_MARGIN;
        };
        int x = clamp(baseX + offsetX, SAFE_MARGIN, maxX);
        int y = clamp(baseY + offsetY, SAFE_MARGIN, maxY);
        return new Position(x, y);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public record Position(int x, int y) {
    }
}
