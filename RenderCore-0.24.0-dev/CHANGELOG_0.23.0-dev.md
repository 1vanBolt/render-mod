# RenderCore 0.23.0-dev - Unified Provider Platform

## Added

- Typed provider categories: renderer backend, spatial upscaler, temporal upscaler, sharpening, frame generation and shadow scheduler.
- Registered Bilinear, Nearest, Bicubic, Lanczos2 and FSR1 spatial paths as independent provider descriptors.
- Registered CAS and RCAS as independent sharpening-stage provider descriptors.
- `RendererBackendProvider` and `ShadowSchedulerProvider` SPIs.
- `RenderCoreProviderCatalog` with explicit provider statuses.
- `RenderPipelineRequest`, `RenderPipelineResolution` and `RenderPipelineResolver`.
- Fail-safe OpenGL fallback when an external or unavailable backend is requested.
- Single-upscaler rule: temporal reconstruction takes precedence; spatial + temporal reconstruction are not stacked.
- Motion-vector/depth/backend checks before temporal upscaling or frame generation can resolve as active.
- `RenderCoreIntegration` optional add-on registration API.
- Reflective discovery of optional APIRender/DX12GL and GGTU installations without hard runtime dependencies.
- Provider status logging in `logs/rendercore.log`.
- Dependency-free `UnifiedProviderCatalogSmokeTest` wired into Gradle `check`.

## Preserved

- Standard Minecraft OpenGL window/context, input and presentation.
- Existing world render scaling and spatial upscaler implementation.
- Existing temporal reconstruction experiment and its diagnostics.
- Sodium settings page, frame telemetry and render target diagnostics.

## Not implemented / not claimed

- No APIRender DX12 or Vulkan device initialization from RenderCore.
- No GGTU code or binaries embedded or redistributed.
- No live Vira/Iris shadow map hook; the scheduler remains experimental policy.
- No validated frame generation present path.
- No automatic migration of APIRender/GGTU settings into RenderCore UI yet.
- No full Gradle build or in-game runtime test in the authoring environment.

## Legal notes

- Vira MIT: behavior/design reference only; no Vira code imported in this milestone.
- APIRender LGPL-3.0-only: external module marker only; no source or binary imported.
- GGTU 1.21.1 NeoForge release marked ARR: external module marker only; no source or binary imported.
