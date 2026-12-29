# RenderCore 0.16.1-dev

## Fixed

- Fixed Gradle evaluation ordering for the LWJGL Vulkan development dependency.
- The `neoForge { version = project.neoforge_version }` block now appears before `dependencies { ... }`, ensuring ModDevGradle creates `additionalRuntimeClasspath` before the dependency is declared.
- Kept the `additionalRuntimeClasspath` declaration: it is required for non-mod Java libraries in development runs targeting Minecraft 1.21.1 and earlier.
- Updated the mod version reported in logs and metadata to `0.16.1-dev`.

## Scope

No Vulkan rendering behavior changed. The 0.16.0 native Vulkan window probe remains experimental and still requires local Gradle build and runtime testing.
