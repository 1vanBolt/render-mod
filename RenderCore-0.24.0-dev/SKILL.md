---
name: rendercore-unified-development
description: Engineering guidance for the RenderCore unified rendering platform on Minecraft 1.21.1 NeoForge, covering provider architecture, OpenGL baseline, APIRender integration boundaries, Vira-style scaling/shadows, GGTU licensing, and mod compatibility.
---

# RenderCore Unified Development Skill

## First actions

1. Read `HANDOFF.md`, `README.md`, `CHANGELOG_*.md`, and `docs/UNIFIED_ARCHITECTURE.md`.
2. Inspect the actual source tree. Do not infer class names, dependency versions, mod IDs, or Gradle tasks from old handoffs.
3. Keep the known-good OpenGL path and preserve a rollback archive before large changes.
4. Label every claim as user-tested, log-confirmed, source-confirmed, compiled-only, or experimental.

## Target environment

- Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21
- Windows 10 / Prism Launcher
- Current reference hardware: i7-9750H, 32 GB RAM, NVIDIA GTX 1650 4 GB + Intel UHD 630
- Mods: Sodium, Iris/MakeUp, Distant Horizons, Create/Aeronautics, HBM/NTM Continuum, Sable, Veil, FancyMenu and JEI

Do not remove working mods as a shortcut. Keep FancyMenu/JEI input and GUI compatibility first-class.

## Architecture rules

- Native OpenGL is the only built-in active backend in 0.23.1-dev.
- `RenderCoreProviderCatalog` describes renderer backends, upscalers, sharpeners, frame generation and shadow scheduling.
- `RenderPipelineResolver` must fail closed, explain every fallback, and always retain OpenGL as the mandatory safe fallback.
- Spatial and temporal reconstruction are mutually exclusive in one render stage.
- Do not expose experimental/external/not-implemented providers as active.
- Never initialize a second native renderer device owned by another mod.
- OpenGL calls stay on the thread with the correct current context.
- Do not block the render thread on long CPU work, fence waits or IPC.
- Keep telemetry for GPU time, CPU time, frame age and frame-time percentiles separate.

## Third-party integration and licensing

### Vira

- The public Vira project lists MIT.
- Preserve its exact copyright/license notice if any source code is imported.
- Current RenderCore includes its own FSR1 EASU/RCAS path and a Vira-style shadow scheduling policy descriptor; it does not copy Vira source in 0.23.1-dev.
- 0.23.1-dev preserves unsized `GL_DEPTH_COMPONENT` during temporal history allocation and adds stage-specific GL error attribution. Treat the suspected `0x502` depth-blit cause as unconfirmed until a new in-game log verifies it.
- Do not claim live Iris shadow-map integration until actual Iris hooks and invalidation are implemented and tested.

### APIRender

- The current project page lists LGPL-3.0-only.
- APIRender replaces the LWJGL-loaded OpenGL library and owns its translation/native backend/presentation lifecycle.
- Do not initialize a competing DX12/Vulkan device inside RenderCore.
- Do not shade/bundle APIRender source or binaries without a compliant LGPL distribution strategy and review of all bundled vendor notices.
- Prefer a documented public API or author-approved provider bridge. External-mod detection is diagnostic only.

### GGTU

- The specific 1.21.1 NeoForge artifact is marked ARR. Do not copy, bundle, decompile, redistribute or port its implementation without explicit permission.
- A separate public NeoGGTU repository currently describes a Minecraft 26.3 codebase under GPL-3.0. That does not change the license of the separate 1.21.1 ARR artifact.
- Prefer an author-approved API/add-on bridge. Otherwise implement independent temporal reconstruction/frame generation without copying GGTU code.
- Never advertise Frame Generation as functional until motion vectors, depth, UI exclusion, presentation, frame pacing and latency are validated.

## Compatibility priorities

1. HBM/NTM Continuum transparent doors and intermittent transparent multiblock machines under APIRender.
2. Sable moving/sub-level visuals: wheels and carts may disappear while ordinary blocks remain visible; investigate Flywheel instancing/backend, sub-level transforms and entity/block-entity rendering.
3. Veil framebuffer/shader/post-process interactions with Iris.
4. Create/Aeronautics contraptions, moving geometry and trains.
5. Distant Horizons and long-distance LOD interaction.

Do not assume a transparency defect has one cause. Separate texture alpha/format, blend/depth state, shader translation, draw ordering, instancing buffers, and render-target compatibility.

## Build and verification

On Windows with JDK 21:

```powershell
.\gradlew.bat build --console=plain
```

Only claim a distributable build after Gradle reports `BUILD SUCCESSFUL` and the expected JAR exists. Java smoke tests/API-shaped stub compiles are not a full NeoForge build or runtime test.

Test on a duplicate Prism instance. At minimum verify:

- OpenGL fallback / normal single Minecraft window
- Sodium page and config persistence
- FancyMenu input/focus/navigation
- JEI toggle, search text, keybinds, recipes/uses
- Create/Aeronautics and Sable moving visuals
- HBM doors and multiblock rendering
- Veil/Iris/MakeUp shader-free baseline then shaderpack pass
- Alt+Tab, resize, resource reload, dimension change and shutdown/restart

## Handoff requirements

Every milestone handoff must list exact source archive/version, files changed, provider availability, license boundaries, tests run, tests not run, build status, artifact names, rollback steps and next bounded task. Never claim an external integration works because its descriptor exists in the registry.
