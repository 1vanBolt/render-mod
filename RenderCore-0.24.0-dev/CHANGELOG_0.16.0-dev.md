# RenderCore 0.16.0-dev

## Dual renderer foundation — first Vulkan output probe

- Added `VulkanWindowProbe`, driven from `RenderFrameEvent.Pre` on the Minecraft client/render thread.
- Creates a second GLFW window with `GLFW_CLIENT_API = GLFW_NO_API`; Minecraft's original OpenGL window is deliberately left visible and unchanged.
- Adds LWJGL Vulkan 3.3.3 bindings as a NeoForge Jar-in-Jar dependency and to the 1.21.1 ModDevGradle runtime classpath.
- Initializes a Vulkan 1.0 instance using GLFW-required surface extensions, creates a GLFW window surface, selects a physical device with one queue family that supports both graphics and present, and creates a logical device with `VK_KHR_swapchain`.
- Creates a MAILBOX swapchain when available (FIFO fallback), image views, a clear-only render pass, framebuffers, one command buffer per swapchain image, one acquire semaphore, per-swapchain-image present semaphores and a fence.
- Submits and presents a Vulkan clear pass once per Minecraft render frame. The dark amber/graphite output is a proof of native Vulkan presentation, not a Minecraft scene.
- Failure path releases partially created Vulkan/GLFW resources, turns the probe setting off and leaves the existing Minecraft OpenGL renderer active. Closing the native window also releases resources and disables the probe.
- New config key: `nativeVulkanProbeEnabled=true` (development default).

## Explicitly not implemented yet

- Hiding the original Minecraft GLFW/OpenGL window.
- Redirecting keyboard, mouse, focus, cursor capture or window sizing from the native window to Minecraft.
- Render Data Bridge, chunk mesh extraction, entities, block entities, particles, model/material translation or mod adapters.
- Rendering any Minecraft world data into Vulkan.
- Switching the active Minecraft renderer to Vulkan or presenting the OpenGL world frame through the native window.
- Swapchain recreation after resize/display changes. The test window is fixed-size and non-resizable.
- DX12 backend, upscaling or frame generation in the Vulkan path.

## Test procedure

1. Build with JDK 21 / Gradle 8.10.2 using `.\build.ps1 build` from PowerShell.
2. Install the resulting JAR in a duplicated Prism instance.
3. Start the client. A separate `RenderCore 0.16 | Vulkan Native Backend Probe` window should appear; Minecraft stays visible.
4. Confirm the Vulkan window displays a dark warm/graphite clear and stays open while Minecraft runs.
5. Close the Vulkan window. Minecraft should continue normally; no world restart should occur.
6. Review `logs/rendercore.log` for the device and swapchain activation line, then resource-release line.
7. If the probe fails, it should auto-disable itself and preserve the original OpenGL window. Share the RenderCore log and the main latest.log exception.

## Verification status

- Source archive derived from `RenderCore-0.15.0-dev-source.zip`: PASS.
- Config key migration/default/save/load path updated: source inspection only.
- New Vulkan class source added with explicit partial-init cleanup: source inspection only.
- Full ModDevGradle compile: NOT RUN (Gradle not installed; network DNS unavailable in the build container).
- Minecraft runtime on GTX 1650: NOT RUN. Treat as an experimental source prototype until the user's local build and launch pass.
