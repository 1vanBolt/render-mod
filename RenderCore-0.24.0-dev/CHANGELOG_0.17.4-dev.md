# RenderCore 0.17.4-dev

- Adds conservative Vulkan queue-drain synchronization after each probe present to isolate WSI/presentation lifecycle issues.
- Increases the bounded swapchain acquire wait to 1 second on the dedicated Vulkan worker thread only.
- Logs Vulkan surface image-count and extent capabilities for diagnosing image-acquire starvation.
- Changes the diagnostic clear color to high-contrast violet so an actually presented image is distinguishable from an unpainted white native window.
- Keeps the indexed cube, depth attachment, runtime GLSL-to-SPIR-V pipeline, and OpenGL fallback.
- Keeps `nativeVulkanProbeEnabled=true` by default and preserves existing config migration.

This build is a diagnostic probe, not the Minecraft world renderer. Full Gradle compilation and runtime validation must be performed on the target Windows/NeoForge setup.
