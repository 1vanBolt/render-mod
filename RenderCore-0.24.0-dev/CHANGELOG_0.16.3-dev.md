# RenderCore 0.16.3-dev

## Fixes
- Fixes the production-runtime missing class `org.lwjgl.vulkan.VkInstance` by making the Jar-in-Jar artifact the default distributable mod JAR.
- Renames the thin Java archive to `-slim.jar` so it cannot be confused with the installable mod.
- Wires the standard `build` lifecycle to create the Jar-in-Jar artifact and verify its metadata plus the embedded `lwjgl-vulkan` dependency JAR.
- Keeps `additionalRuntimeClasspath` for NeoForge 1.21.1 development runs.

## User test note
- The 0.16.2 runtime failure handler disables and saves `nativeVulkanProbeEnabled=false`. Re-enable it after installing 0.16.3.

## Verification
- Source/archive structure and Gradle task wiring reviewed.
- Full Gradle build and Minecraft runtime test were not run in this environment.
