# RenderCore 0.24.0-dev Build Status

## Scope

Early native-renderer bootstrap for an APIRender-derived OpenGL-compatible DLL. The native backend is opt-in and disabled by default. This milestone does not bundle APIRender DLLs and does not claim that DX12/Vulkan GPU execution has been validated.

## Verification

- Native backend enum, bootstrap and state classes compiled with JDK 21 (`javac --release 21`).
- `NativeRendererBackendSmokeTest` passed.
- Isolated bootstrap scenarios passed: disabled configuration -> `DISABLED`; enabled with missing DLL -> `FALLBACK_OPENGL`; enabled with a valid PE-signature test DLL on simulated Windows x64 -> `PREPARED`.
- RenderCore config classes compiled against a minimal NeoForge `FMLPaths` stub.
- Mixin plugin compiled against the expected Mixin interface signatures using minimal stubs.
- `rendercore.mixins.json` parsed successfully.
- Full Gradle build not run in this authoring environment: the project uses `build.ps1` to download Gradle 8.10.2 on Windows; that Windows build path is unavailable here.
- No Minecraft runtime, LWJGL DLL-load, GPU execution, swapchain, shader-pack or mod compatibility test performed.

## Windows build

```powershell
.\build.ps1 build --console=plain
```

Expected artifact: `build/libs/rendercore-0.24.0-dev.jar`.

## Current config

```properties
nativeRendererEnabled=false
nativeRendererBackend=opengl
nativeLibraryPath=
```

Keep these defaults for the first launch. Do not enable a native backend until a compatible DLL and its runtime dependencies are available in the expected local layout.
