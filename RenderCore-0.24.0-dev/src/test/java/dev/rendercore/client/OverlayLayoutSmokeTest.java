package dev.rendercore.client;

import dev.rendercore.config.OverlayAnchor;

/** Standalone regression test for overlay anchors, offsets and screen-edge clamping. */
public final class OverlayLayoutSmokeTest {
    public static void main(String[] args) {
        int sw = 1920, sh = 1080, bw = 280, bh = 50;
        var tl = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.TOP_LEFT, 0, 0);
        var tr = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.TOP_RIGHT, 0, 0);
        var bl = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.BOTTOM_LEFT, 0, 0);
        var br = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.BOTTOM_RIGHT, 0, 0);
        var center = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.CENTER, 0, 0);
        require(tl.x() == 8 && tl.y() == 8, "top-left anchor");
        require(tr.x() == sw - bw - 8 && tr.y() == 8, "top-right anchor");
        require(bl.x() == 8 && bl.y() == sh - bh - 8, "bottom-left anchor");
        require(br.x() == sw - bw - 8 && br.y() == sh - bh - 8, "bottom-right anchor");
        require(center.x() == (sw - bw) / 2 && center.y() == (sh - bh) / 2, "center anchor");
        var shifted = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.TOP_LEFT, 100, 40);
        require(shifted.x() == 108 && shifted.y() == 48, "positive offsets move right and down");
        var clamped = OverlayLayout.compute(sw, sh, bw, bh, OverlayAnchor.BOTTOM_RIGHT, 900, 900);
        require(clamped.x() == sw - bw - 8 && clamped.y() == sh - bh - 8, "off-screen offsets are clamped");
        System.out.println("OverlayLayoutSmokeTest passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
