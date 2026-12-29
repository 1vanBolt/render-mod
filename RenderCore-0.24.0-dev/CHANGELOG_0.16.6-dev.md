# RenderCore 0.16.6-dev — LWJGL Vulkan bootstrap visibility fix

## Root cause

The 0.16.5 runtime log still failed at `GLFWVulkan.glfwCreateWindowSurface` with `NoClassDefFoundError: org/lwjgl/vulkan/VkInstance`. The GLFW binding is supplied by Minecraft in the `MC-BOOTSTRAP` module layer, while an ordinary Jar-in-Jar dependency can be isolated in the mod dependency layer. The Vulkan binding therefore was not visible to the already-loaded GLFW module even if the outer mod archive contained the nested JAR.

## Fix

- Keep `org.lwjgl:lwjgl-vulkan:3.3.3` on `implementation` for compilation and `additionalRuntimeClasspath` for the NeoForge 1.21.1 development run.
- Build a wrapper JAR from the upstream LWJGL Vulkan binding classes.
- Mark the wrapper with `FMLModType: LIBRARY` and `Automatic-Module-Name: org.lwjgl.vulkan`, so FML loads it on the shared library classpath visible to Minecraft's bootstrap GLFW module.
- Embed the wrapper using ModDevGradle's documented `jarJar files(taskProvider)` pattern.
- Strengthen `verifyDistributableJar` to inspect the inner JAR manifest and confirm `org/lwjgl/vulkan/VkInstance.class` is present.

## Verification status

Source archive and Gradle task wiring were checked statically. A complete Gradle build and Windows/NeoForge runtime test were not available in the authoring environment.


## Follow-up finding
The 0.16.6 code was in fact loaded (the stack trace contains `rendercore@0.16.6-dev`), but `RenderCore.VERSION` was stale and printed 0.16.5-dev. The `NoClassDefFoundError` occurred specifically when calling GLFW's `GLFWVulkan.glfwCreateWindowSurface`, whose signature references `VkInstance` across the bootstrap/mod classloader boundary. See 0.16.7-dev for the direct Win32 Vulkan surface path.
