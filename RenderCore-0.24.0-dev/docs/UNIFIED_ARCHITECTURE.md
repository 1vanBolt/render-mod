# RenderCore Unified Architecture

## Goal

One RenderCore configuration and provider system for renderer backends, spatial/temporal reconstruction, frame generation, sharpening and shadow scheduling. The initial unified milestone creates the architecture and explicit integration boundaries; it does not pretend all third-party engines have already been merged.

## Current runtime flow

```text
Minecraft 1.21.1 + NeoForge + Sodium + Iris + mods
        |
        v
Normal Minecraft OpenGL context / render thread
        |
        +--> RenderCore world target scaling
        +--> RenderCore spatial FSR1 EASU / RCAS
        +--> Experimental temporal reconstruction (disabled by default)
        |
        v
Vanilla framebuffer + GUI/HUD + window presentation
```

No capture/readback/IPC or second renderer window exists in this branch.

## Provider domains

### Renderer backend

- `opengl`: built-in and available. This is the only backend that RenderCore initializes in this milestone.
- APIRender 5.1.1 Java sources are available in a source package and are being mapped for an LGPL-compliant in-process port. The native DX12/Vulkan GL-compatibility engine is still supplied only as DLLs; its C/C++ source/build project is not present. Until a supported native source/build or author-approved ABI is obtained, DX12/Vulkan remain unavailable descriptors and RenderCore must not claim they are integrated.

### Spatial / temporal upscaling

- `rendercore.fsr1`: existing spatial EASU + optional RCAS path; available on the current OpenGL pipeline.
- `rendercore.camera_reprojection`: experimental; previous tests observed OpenGL error `0x502` during fullscreen composite.
- `ggtu.temporal`: external descriptor. No GGTU implementation is copied or bundled.

### Sharpening

- `rendercore.cas`: existing AMD CAS adaptive sharpening pass.
- `rendercore.rcas`: existing AMD RCAS sharpening pass; declared compatible with the FSR1 spatial path, not the experimental temporal path.

Sharpening is a separate stage and cannot run without an active reconstruction path in this resolver milestone.

### Frame generation

- `rendercore.framegen`: not implemented as an in-game presentation path. CPU-side frame algorithms do not count as a working FG renderer.
- `ggtu.framegen`: external descriptor only. It must not be enabled without an author-approved integration boundary and valid motion/depth/presentation contracts.

### Shadow scheduling

- `vira.shadow_policy`: experimental policy descriptor. The existing `ShadowUpdateScheduler` can calculate intervals, but it does not yet hook Iris' real shadow-map lifecycle or invalidate on all moving casters.

## Resolver rules

1. OpenGL is the mandatory safe fallback.
2. A provider with status other than `AVAILABLE` is never auto-activated.
3. Exactly one spatial or temporal reconstruction provider may be active for one render stage.
4. Temporal upscaling requires declared motion/depth inputs when the provider says it needs them.
5. Frame generation requires provider availability and its declared motion/depth/optical-flow inputs.
6. Shader-pack compatibility must be explicit.
7. Fallbacks add a human-readable diagnostic; there is no silent success state.

## Optional integration API

An add-on may implement `RenderCoreIntegration` and register through `RenderCore.registerIntegration(...)`. It can register providers in the typed registries exposed by `RenderCoreProviderCatalog`. Integrations must use unique stable IDs, declare capability requirements truthfully, avoid bundling restricted code, and never steal a renderer device owned by another mod.

The SPI is an extension seam, not proof that APIRender or GGTU currently exposes a usable integration API.

## License constraints (verified 2026-12-28)

- Vira's CurseForge page lists MIT. This branch does not copy Vira code. Existing RenderCore EASU/RCAS uses the AMD FidelityFX FSR1 MIT notice already included in the repository. A future Vira code port must preserve Vira's exact notice.
- APIRender's current CurseForge page lists LGPL-3.0-only. Its implementation and bundled binaries are not included here. A future integration needs a documented API or an LGPL-compliant distribution/build strategy plus review of every bundled third-party license.
- GGTU's 1.21.1 NeoForge release is marked ARR. No code/binary may be incorporated without permission. A separate public NeoGGTU repository is for Minecraft 26.3 and says GPL-3.0; do not apply that license retroactively to the distinct 1.21.1 ARR release.

## Next stages

### 0.23.1 - UI and real capability discovery

- Display registered provider state/reason in Sodium diagnostics.
- Read actual installed mod IDs and capability flags rather than guessing from project names.
- Add config migration for stable provider IDs without breaking existing enum-based settings.

### 0.24 - Vira functionality

- Stabilize FSR1 spatial path and preserve notices.
- Implement Iris shadow-map adapter only after inspecting Iris 1.8.14 source hooks.
- Add invalidation for camera/projection changes, dimension changes and moving casters/contraptions.

### 0.25 - APIRender-derived native renderer port

- Java-side source map is documented in `docs/APIRENDER_PORT_MAP.md`.
- Refactor the early LWJGL library bootstrap, JNI bridge, configuration migration and world-render hooks into RenderCore-owned components.
- Obtain the native DX12/Vulkan engine source/build project or an author-supported integration package before modifying or rebuilding the native engine.
- Preserve the OpenGL fallback and keep one world-render lifecycle; do not run RenderCore scaling and native scaling independently.
- Validate Sable/Veil/HBM/NTM/Create separately; provider registration does not fix those render-path bugs.

### 0.26 - GGTU integration study

- Ask the author for permission/API for the 1.21.1 ARR release.
- If unavailable, implement independent temporal reconstruction/frame generation without copying GGTU code.
- Do not advertise frame generation until motion vectors, depth, UI exclusion, presentation, frame pacing and latency are validated.
