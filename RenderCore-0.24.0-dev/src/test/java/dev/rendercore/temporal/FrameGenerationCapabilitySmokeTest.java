package dev.rendercore.temporal;

import java.util.List;

/** Dependency-free GPU/API gating tests for the FG provider report. */
public final class FrameGenerationCapabilitySmokeTest {
    private FrameGenerationCapabilitySmokeTest() { }

    public static void main(String[] args) {
        List<String> gtx = FrameGenerationCapabilityReport.build(
                "NVIDIA GeForce GTX 1650/PCIe/SSE2", "OpenGL 3.3.0 NVIDIA 566.14");
        require(contains(gtx, "DLSS Super Resolution", "UNSUPPORTED"), "GTX 1650 must not advertise DLSS SR");
        require(contains(gtx, "DLSS Frame Generation", "UNSUPPORTED"), "GTX 1650 must not advertise DLSS FG");
        require(contains(gtx, "FSR FG 3.1.6", "BLOCKED"), "OpenGL must be marked as a missing official FSR FG backend");

        List<String> rtx50 = FrameGenerationCapabilityReport.build(
                "NVIDIA GeForce RTX 5090", "Direct3D 12");
        require(contains(rtx50, "DLSS Super Resolution", "detected"), "RTX 50 must be detected for DLSS SR");
        require(contains(rtx50, "DLSS Frame Generation", "detected"), "RTX 50 must be detected for DLSS FG");
        require(contains(rtx50, "DLSS Multi Frame Generation", "detected"), "RTX 50 must be detected for DLSS MFG");

        List<String> arc = FrameGenerationCapabilityReport.build("Intel Arc A770", "Direct3D 12");
        require(contains(arc, "Intel XeSS-FG", "detected"), "Arc/DX12 must be detected for XeSS-FG");
        System.out.println("FrameGenerationCapabilitySmokeTest: PASS");
    }

    private static boolean contains(List<String> lines, String text, String expected) {
        return lines.stream().anyMatch(line -> line.contains(text) && line.contains(expected));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
