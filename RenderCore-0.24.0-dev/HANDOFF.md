# RenderCore 0.23.1-dev Handoff

## Milestone

0.23.1-dev is a focused temporal-history depth-format and GL-error-attribution patch on top of the 0.23.0-dev unified provider architecture.

## User target

- Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21
- Windows 10 22H2 / Prism Launcher
- Intel Core i7-9750H, 32 GB RAM
- NVIDIA GTX 1650 4 GB + Intel UHD 630
- Sodium 0.8.15 + Config API, Iris 1.8.14, MakeUp, DH, Create/Aeronautics, HBM/NTM Continuum, Sable, Veil, FancyMenu, JEI

Do not remove working mods as a shortcut. FancyMenu/JEI input and UI behavior are first-class requirements.

## Architecture truth

- Minecraft still uses the normal OpenGL context, window, input and presentation.
- Existing world render scaling and FSR1 EASU/RCAS remain in process.
- The provider catalog describes OpenGL, APIRender, GGTU, existing spatial upscalers, CAS/RCAS sharpening, Vira-style shadow scheduling and RenderCore experiments.
- APIRender and GGTU are external descriptors only. No APIRender or GGTU code/binary is included or controlled.
- This is not a D3D12 renderer and not a merged distribution of all three mods.

## 0.23.1-dev temporal patch

- `TemporalColorHistory` preserves an unsized `GL_DEPTH_COMPONENT` source format instead of silently coercing it to `GL_DEPTH_COMPONENT24`; the copy path now checks its framebuffer setup and color/depth blit immediately.
- Camera motion-vector, experimental optical-flow and temporal-composite passes have separate GL error boundaries, including target allocation and state restoration.
- Timer-query completion is included in each GPU pass boundary; stale GL errors are logged and cleared before the next temporal stage.

**Root cause is not yet confirmed.** The 0.23.0 log only checked `glGetError()` after temporal `glDrawArrays`, so `0x502` could have been left by history copy, camera motion vectors, optical flow, timer queries, or the composite itself. In the uploaded log the history capture later reports `captures=48 | failures=0`, which makes a persistent history-copy failure less likely. Optical flow was enabled and lacked its own GL error check in 0.23.0; it is now isolated so a failing optical-flow pass can fall back to camera-only reprojection instead of poisoning the later composite.

## Added source

- `engine/ProviderKind.java`
- `engine/RendererApi.java`
- `engine/RendererBackendProvider.java`
- `engine/ShadowSchedulerProvider.java`
- `engine/SharpeningProvider.java`
- `engine/RenderCoreIntegration.java`
- `engine/ExternalModDiscovery.java`
- `engine/RenderCoreProviderCatalog.java`
- `engine/RenderPipelineRequest.java`
- `engine/RenderPipelineResolution.java`
- `engine/RenderPipelineResolver.java`
- `UnifiedProviderCatalogSmokeTest.java`

The existing `ProviderRegistry` / `ProviderInfo` / `ProviderStatus` and upscaler/frame-generation SPIs were extended.

## Resolver behavior

- Native OpenGL is the mandatory fallback.
- Providers not marked AVAILABLE cannot be selected.
- Spatial and temporal reconstruction are mutually exclusive.
- Temporal and frame-generation requirements are checked against motion-vector/depth/optical-flow declarations.
- Experimental Vira shadow policy and temporal reconstruction fail closed.
- APIRender/GGTU detection does not initialize external backends or bypass licenses.

## License boundary

- Vira: MIT; no Vira source copied in 0.23.1-dev.
- APIRender: LGPL-3.0-only; external marker only.
- GGTU 1.21.1 NeoForge: ARR; external marker only. Do not copy/bundle without author permission. The public GitHub NeoGGTU repository linked from Modrinth describes a separate 26.3 codebase under GPL-3.0, not the 1.21.1 release.
- Existing AMD FSR1/CAS/RenderScale license notices remain intact.

## Verification performed in authoring environment

- Source patch reviewed against the archived 0.23.0-dev project.
- Full Java/Gradle compilation and Minecraft runtime validation are still required for this patch.
- `javac --release 21` had previously compiled the dependency-free provider architecture and smoke test in 0.23.0-dev.
- `UnifiedProviderCatalogSmokeTest` passed:
  `PASS | backends=3 | upscalers=3 | framegen=2 | shadows=1`
- Full Gradle build was not run: Gradle is unavailable in the authoring container and this environment cannot fetch the wrapper distribution.
- No Windows runtime or Minecraft launch was performed.

## Build on Windows

```powershell
.\gradlew.bat build --console=plain
```

Expected artifact: `build/libs/rendercore-0.23.1-dev.jar`.

## Next task

Build 0.23.1-dev on Windows and test temporal reconstruction with shaders disabled first. Inspect `rendercore.log` for the newly separated error messages: `temporal color/depth history blit`, `camera motion-vector draw/timer end`, `optical-flow draw/timer end`, `temporal composite setup`, `temporal fullscreen composite draw/timer end`, and the corresponding state-restore checks. Keep the spatial FSR1 fallback available. Do not integrate restricted GGTU source without explicit permission.

## 0.24.0-dev — APIRender-derived native bootstrap

- Early bootstrap now runs from `RenderCoreMixinPlugin.onLoad()` via `rendercore.mixins.json`.
- Native backend is opt-in (`nativeRendererEnabled=false` by default); choices are `opengl`, `dx12`, `vulkan`, `dx11`.
- Local native library lookup: `rendercore/natives/<DLL>` or `nativeLibraryPath` in `config/rendercore.properties`; optional future bundled resource path is `/natives/rendercore/<DLL>`.
- Bootstrap validates Windows x64 and PE signature, records SHA-256, sets `org.lwjgl.opengl.libname` and reflectively sets LWJGL `Configuration.OPENGL_LIBRARY_NAME`.
- `PREPARED` only means the library override is set. No actual DLL load, JNI bridge, GPU execution, swapchain, or Minecraft render validation is claimed.
- No APIRender DLLs are bundled. Do not copy the native binaries into the distributable until APIRender native-source availability and redistribution/license obligations are resolved.
- Verified with Java 21 isolated smoke scenarios: disabled -> `DISABLED`; enabled without DLL -> `FALLBACK_OPENGL`; enabled with a valid PE-signature test DLL on simulated Windows x64 -> `PREPARED`.
- Full Gradle/NeoForge build and in-game validation remain pending on the user's Windows development machine.
