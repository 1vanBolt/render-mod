# RenderCore 0.17.7-dev

## Direct3D 12 presentation probe

- Added a separate Windows `GLFW_NO_API` test window using LWJGL bgfx 3.3.3.
- Explicitly requests `BGFX_RENDERER_TYPE_DIRECT3D12` and rejects silent backend fallback.
- Configures a cyan clear-only view and drives bgfx frames from the Minecraft render-frame callback.
- bgfx owns D3D12/DXGI swapchain and present lifecycle; Minecraft continues to render through the existing OpenGL path.
- Added a schema 1->2 config migration: D3D12 probe enabled by default; Vulkan probe disabled to avoid two simultaneous test windows.
- Kept the Vulkan probe as an opt-in fallback.
- Added the bgfx BSD 2-Clause notice and updated Jar-in-Jar packaging for the LWJGL bgfx 3.3.3 binding plus Windows native payload.

## Scope

This validates only a native D3D12 clear/presentation window. Minecraft scene rendering, GUI, input forwarding, backend hot-switch and frame generation are not connected. Full Gradle build and Windows runtime validation remain outstanding.
