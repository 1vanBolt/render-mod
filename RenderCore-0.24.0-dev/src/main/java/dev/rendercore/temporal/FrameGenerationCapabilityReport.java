package dev.rendercore.temporal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Hardware/API capability report. A listed provider is not implied to be integrated. */
public final class FrameGenerationCapabilityReport {
    private FrameGenerationCapabilityReport() { }

    public static List<String> build(String renderer, String graphicsApi) {
        String gpu = renderer == null ? "unknown GPU" : renderer;
        String api = graphicsApi == null ? "unknown API" : graphicsApi;
        String normalized = gpu.toLowerCase(Locale.ROOT);
        String normalizedApi = api.toLowerCase(Locale.ROOT);
        boolean nvidia = normalized.contains("nvidia") || normalized.contains("geforce");
        boolean amd = normalized.contains("amd") || normalized.contains("radeon");
        boolean rtx = nvidia && normalized.contains("rtx");
        boolean rtx40 = rtx && (normalized.contains("rtx 40") || normalized.contains("rtx 50"));
        boolean rtx50 = rtx && normalized.contains("rtx 50");
        boolean arc = normalized.contains("intel arc");
        boolean dx12 = normalizedApi.contains("direct3d 12") || normalizedApi.contains("directx 12");
        boolean vulkan = normalizedApi.contains("vulkan");
        boolean officialFsrApi = dx12 || vulkan;

        List<String> lines = new ArrayList<>();
        lines.add("GPU=" + gpu + " | API=" + api);
        lines.add("AMD FSR SR 2.3.4 / 3.1.6: BLOCKED — official SDK backend is DX12/Vulkan; current OpenGL path needs a separate port. Color history/depth/motion vectors/jitter are not fully integrated yet.");
        lines.add("AMD FSR FG 3.1.6: " + (officialFsrApi
                ? "API family detected; needs depth, motion vectors and swapchain/present integration."
                : "BLOCKED — official SDK backend is DX12/Vulkan; OpenGL requires a separate implementation/port."));
        lines.add("AMD FSR Upscaling 4.1.2 ML: " + (amd
                ? "AMD GPU family detected; exact supported SKU/driver must be checked against the SDK."
                : "UNSUPPORTED GPU family — current ML implementation targets supported AMD Radeon/Ryzen hardware."));
        lines.add("AMD FSR Frame Generation 4.0.2 ML: " + (amd && officialFsrApi
                ? "AMD/API family detected; exact GPU/driver support still requires SDK validation."
                : "UNSUPPORTED here — requires a compatible AMD GPU and DX12/Vulkan backend."));
        lines.add("NVIDIA DLSS Super Resolution: " + (rtx
                ? "RTX hardware family detected; Streamline/backend and temporal inputs are not integrated."
                : "UNSUPPORTED — DLSS Super Resolution requires GeForce RTX; this GPU is not RTX."));
        lines.add("NVIDIA DLSS Frame Generation: " + (rtx40 && dx12
                ? "RTX 40+ / DX12 detected; Streamline integration and present hook are still missing."
                : "UNSUPPORTED — requires RTX 40+ and DirectX 12; current GPU/API do not qualify."));
        lines.add("NVIDIA DLSS Multi Frame Generation: " + (rtx50 && dx12
                ? "RTX 50+ / DX12 detected; Streamline integration and present hook are still missing."
                : "UNSUPPORTED — MFG requires RTX 50+ and DirectX 12; current GPU/API do not qualify."));
        lines.add("Intel XeSS-FG: " + (arc && dx12
                ? "Arc / DX12 detected; XeLL and XeSS-FG integration are still missing."
                : "UNSUPPORTED — XeSS-FG requires DirectX 12 and Intel Arc XMX hardware."));
        lines.add("RenderCore Optical Flow: EXPERIMENTAL CORE ONLY — CPU algorithms exist, but live vector generation and swapchain presentation are not connected.");
        return List.copyOf(lines);
    }

    public static String compactSummary(String renderer, String graphicsApi) {
        String normalizedGpu = renderer == null ? "" : renderer.toLowerCase(Locale.ROOT);
        String normalizedApi = graphicsApi == null ? "" : graphicsApi.toLowerCase(Locale.ROOT);
        boolean nvidia = normalizedGpu.contains("nvidia") || normalizedGpu.contains("geforce");
        boolean rtx = nvidia && normalizedGpu.contains("rtx");
        boolean rtx40 = rtx && (normalizedGpu.contains("rtx 40") || normalizedGpu.contains("rtx 50"));
        boolean rtx50 = rtx && normalizedGpu.contains("rtx 50");
        boolean dx12 = normalizedApi.contains("direct3d 12") || normalizedApi.contains("directx 12");
        boolean vulkan = normalizedApi.contains("vulkan");
        return "DLSS-SR=" + (rtx ? "RTX-detected" : "no-RTX")
                + " | DLSS-FG=" + (rtx40 && dx12 ? "RTX40+ / DX12" : "unavailable")
                + " | DLSS-MFG=" + (rtx50 && dx12 ? "RTX50+ / DX12" : "unavailable")
                + " | FSR-FG=" + ((dx12 || vulkan) ? "DX12/Vulkan API" : "needs-DX12/Vulkan");
    }
}
