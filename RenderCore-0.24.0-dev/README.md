# RenderCore 0.24.0-dev - Native Renderer Bootstrap

RenderCore is a client-side rendering platform for Minecraft 1.21.1 NeoForge 21.1.265.
This milestone establishes a unified provider architecture over the existing in-process OpenGL renderer. It does not yet merge or replace the internals of APIRender or GGTU.

## What changed in 0.24.0-dev

- Added an early Mixin-plugin bootstrap for APIRender-style OpenGL-compatible native libraries.
- Added opt-in DX12/Vulkan/DX11 backend selection and safe OpenGL fallback.
- Added local DLL resolution, PE validation, SHA-256 diagnostics and LWJGL library override setup.
- No native DLLs are bundled and no APIRender native engine code is claimed as integrated. See `docs/NATIVE_BOOTSTRAP_0.24.0.md`.

## Previous 0.23.1-dev changes

This patch is based on the 0.23.0-dev unified provider platform and targets the reported temporal reconstruction GL error.

- Preserve a queried unsized `GL_DEPTH_COMPONENT` format when allocating temporal history.
- Use `GL_FLOAT` for allocation of unsized depth history.
- Attribute OpenGL errors separately across history copy, camera motion vectors, optical flow, temporal setup/draw, GPU timer queries and state restoration.
- Clear and log pre-existing GL errors so a stale error is not automatically blamed on the later composite. The actual origin of the previous `0x502` remains unconfirmed until a new runtime log is produced.

The 0.23.0-dev provider architecture remains unchanged:

- Added typed provider categories for renderer backends, spatial/temporal upscalers, frame generation and shadow scheduling.
- Added a unified provider catalog and fail-safe pipeline resolver.
- Added explicit provider states: available, experimental, external-required, external-present and not-implemented.
- Registered the existing Bilinear, Nearest, Bicubic, Lanczos2 and FSR1 spatial paths as separate providers.
- Registered CAS and RCAS as independent sharpening-stage providers.
- Added optional add-on registration through `RenderCore.registerIntegration(RenderCoreIntegration)`.
- Added best-effort optional-mod detection for APIRender/DX12GL and GGTU without hard dependencies.
- Added diagnostics explaining why a requested provider is unavailable.
- Enforced one reconstruction provider at a time; temporal and spatial upscalers are never stacked by the resolver.
- Kept the standard Minecraft OpenGL window, framebuffer, input and presentation path unchanged.

## Provider status in this milestone

| Module | Current state | Notes |
|---|---|---|
| Native OpenGL | Available | Only built-in active renderer backend |
| FSR 1 EASU + RCAS | Available | Existing RenderCore spatial path; AMD MIT notice retained |
| Vira-style shadow policy | Experimental | Scheduling policy only; live Iris shadow-map integration is not connected |
| CAS / RCAS | Available | Existing sharpening shaders, selected independently from reconstruction |
| Camera Reprojection | Experimental | 0.23.1-dev isolates GL errors in history copy, camera vectors, optical flow, timer queries and composite; root cause requires a new in-game test |
| APIRender DX12/Vulkan | External | Detected if installed; RenderCore does not initialize or control its native backend |
| GGTU temporal / frame generation | External | No code/binary redistribution and no direct control API in this milestone |
| RenderCore frame generation | Not implemented | Frame algorithms are not a validated in-game presentation path |

## Licensing and integration boundaries

- Vira is MIT-licensed. Existing RenderCore FSR1 functionality is independently maintained; no Vira source is copied in this milestone. Any future Vira code port must retain its exact copyright/license notice.
- APIRender is LGPL-3.0-only. It remains an external renderer until a documented integration boundary is available. Do not copy or shade its implementation/binaries into RenderCore without complying with LGPL and all bundled third-party notices.
- The GGTU 1.21.1 NeoForge release is marked ARR. Do not copy, bundle, decompile or redistribute its implementation without explicit permission. The separate public NeoGGTU repository currently describes a Minecraft 26.3 codebase under GPL-3.0; that does not change the license of the 1.21.1 ARR release.
- The provider SPI is designed so an author-approved add-on can register providers without RenderCore embedding restricted code.

See `NOTICE.md` and `docs/UNIFIED_ARCHITECTURE.md` for the detailed boundary and roadmap.

## Build on Windows

Use JDK 21 from PowerShell in the project root:

```powershell
.\build.ps1 build --console=plain
```

Expected mod JAR:

```text
build/libs/rendercore-0.24.0-dev.jar
```

This source archive does not contain a compiled JAR. The native bootstrap classes and config types passed isolated Java 21 compilation/smoke checks; the full Gradle build and Minecraft runtime test have not been performed in the authoring environment.

## Rollback

Keep the previous JAR. To roll back, remove `rendercore-0.24.0-dev.jar` and restore the previous known-good RenderCore build.
