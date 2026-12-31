# RenderCore 0.24.0-dev — Native Renderer Bootstrap

## Added
- Added a Mixin config plugin that invokes the native bootstrap before Minecraft initializes LWJGL OpenGL.
- Added explicit native backend selection: OpenGL, DX12, Vulkan and DX11.
- Added safe local-library resolution from `rendercore/natives/` and optional bundled resources under `/natives/rendercore/`.
- Added PE signature validation, SHA-256 diagnostics, atomic extraction and early boot-state properties.
- Added a single RenderCore config surface for native backend enablement, backend choice and optional library path.
- Added early bootstrap diagnostics to `logs/rendercore.log`.

## Safety / current limitations
- Native backend is disabled by default.
- No APIRender DLLs are bundled in this build because the native engine source and redistribution conditions have not yet been established.
- `PREPARED` means only that LWJGL's OpenGL library override was configured; it does not prove that the DLL loaded or that rendering/presentation works.
- Native bootstrap is Windows x64 only. OpenGL remains the fallback.
- No native engine source was modified; no frame capture, CPU readback, IPC, second window or second GPU device was introduced.

## Validation
- Java 21 syntax validation and focused bootstrap tests: pending in this environment.
- Gradle build and Minecraft launch: not run; this environment does not provide the Windows `gradlew.bat` runtime used by the project.
