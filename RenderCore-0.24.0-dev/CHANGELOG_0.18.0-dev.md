# RenderCore 0.18.0-dev — standalone renderer bootstrap

- Added a separate Java source set that builds `rendercore-bootstrap-0.18.0-dev-windows-x64.jar`.
- The bootstrap runs in its own JVM without Minecraft, NeoForge, Sodium, Iris, Veil, FancyMenu, or other mod classloaders.
- It creates a Win32 GLFW `NO_API` window, explicitly requests bgfx Direct3D 12, checks the actual renderer, then tries Direct3D 11 only as a control if D3D12 was rejected. Vulkan is never accepted as a Direct3D success.
- On success it continuously clears the external window to cyan and keeps the process alive, allowing the user to start Prism/Minecraft afterward.
- The mod-side D3D12/Vulkan probes are disabled by config schema migration 2->3 to avoid running a second native backend inside Minecraft during this isolation test. Existing OpenGL scaling, telemetry, temporal diagnostics, and other mod functionality are unchanged.
- Added `run-rendercore-bootstrap.bat`.

## Interpretation

- If standalone reports `Direct3D 12` and shows cyan, D3D12/bgfx can initialize before Minecraft. The next step is a separate-process bridge (IPC/shared DXGI texture) or an in-process early bootstrap; this diagnostic itself does not yet share frames with Minecraft.
- If standalone still reports Vulkan after requesting D3D12 and D3D11, Minecraft startup order is not the sole cause. The issue is in bgfx's native backend setup, the platform-data/Win32 surface, driver/runtime, or the packaged native library.
- If D3D12 fails but D3D11 succeeds, the problem is specific to the D3D12 path.

## Build and run

```powershell
.\gradlew.bat build --console=plain
.\run-rendercore-bootstrap.bat
```

The mod JAR remains `build/libs/rendercore-0.18.0-dev.jar`. The standalone bootstrap JAR is `build/libs/rendercore-bootstrap-0.18.0-dev-windows-x64.jar`.

## Verification status

Source and archive structure were checked in the authoring environment. Full Gradle compilation and native Windows execution have not been run here; user-side build/runtime confirmation is required.
