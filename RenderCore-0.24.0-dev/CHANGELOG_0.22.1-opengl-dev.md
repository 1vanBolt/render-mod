# RenderCore 0.22.1-opengl-dev

## OpenGL-only rollback build

- Retains the 0.22.0 OpenGL-side world render scaling, spatial upscaling, sharpening, temporal reconstruction experiment, telemetry and Sodium settings UI.
- Removes the standalone native D3D12 bootstrap and native D3D12/Vulkan probe source.
- Removes the final-frame capture hook from `Window.updateDisplay`; no PBO frame capture or shared-memory image transport is active.
- Removes the external-window keyboard/mouse IPC bridge and focus mirroring mixins. Minecraft uses its original GLFW window, input handlers, OpenGL context and normal swap/presentation path.
- Keeps only `MinecraftMainRenderTargetAccessor` and `GameRendererMixin` in the mixin config.
- No frame-generation or DX12 functionality is claimed by this rollback build.

## Verification status

- Source/archive structure and forbidden-path scans: to be verified in this handoff.
- Full Gradle build and Minecraft runtime test: not executed in the authoring environment. Build on Windows with JDK 21 using `./gradlew.bat build --console=plain`.
