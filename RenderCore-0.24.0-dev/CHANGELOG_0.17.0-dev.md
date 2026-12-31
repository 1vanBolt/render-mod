# RenderCore 0.17.0-dev

## Native Vulkan geometry milestone

- Added a native indexed 3D cube test scene in the independent Vulkan window.
- Added 24 position/color vertices and 36 uint32 indices using Vulkan vertex and index buffers.
- Added a device-local depth image and depth attachment to the render pass.
- Added a graphics pipeline with runtime GLSL 450 to SPIR-V compilation through LWJGL Shaderc.
- Added push-constant MVP transform and indexed draw commands.
- Included early and late fragment-test stages in the external render-pass dependency for depth-attachment synchronization.
- Embedded LWJGL Shaderc 3.3.3 Java classes and Windows native DLL as a Jar-in-Jar library.
- Added one-time config schema migration so older configs default `nativeVulkanProbeEnabled` to true.
- Probe failures and closing the test window no longer overwrite the saved preference.

## Scope

This remains a standalone Vulkan test cube. Minecraft chunk meshes, entities, textures, FancyMenu, JEI, input forwarding, hiding the original Minecraft window, and final composition are not implemented.

## Validation status

Source-level and archive-structure checks only. Full Gradle compilation and in-game Vulkan shader/pipeline validation must be performed on the user's Windows development setup.
