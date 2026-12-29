# RenderCore — Handoff / Development Context

> Read this file before continuing work. It records the project's purpose, constraints, current state, and next tasks. The live GitHub state takes precedence if this document becomes stale.

## 1. Purpose and architecture

RenderCore targets Minecraft 1.21.1 NeoForge. Long-term goal: a unified renderer integration that can translate Minecraft/LWJGL OpenGL-facing commands into a native GPU backend, with real world rendering on DX12 first and Vulkan later, retaining OpenGL fallback.

This is NOT a frame-capture wrapper. Do not introduce PBO readback, CPU frame copies, shared-memory/IPC frame transport, a second presentation process, or a design that renders the world in OpenGL and merely captures the finished frame for DX12.

Practical user testing priority: stable OpenGL first, then Iris + MakeUp compatibility. Architectural native backend target: DX12, then Vulkan, with OpenGL fallback.

## 2. User goals and compatibility constraints

- Target: Minecraft 1.21.1, NeoForge 21.1.265, Java 21.
- Do not solve performance by casually removing functional mods. Prefer renderer/config/compatibility fixes.
- Preserve Sodium/Iris integration and shader compatibility.
- FancyMenu and JEI are first-class compatibility targets: custom screens, overlays, search widgets, input/focus, mouse and camera interaction. Never assume stock Minecraft UI.
- Keep Create/Flywheel, Distant Horizons, HBM/NTM and moving/sub-level rendering in mind.
- Known regression cases:
  - HBM/NTM DE transparent-door rendering remains a compatibility test case.
  - Sable moving/sub-level visuals (wheels/cart) can disappear while ordinary blocks render. Treat this as a moving-object/sub-level render-path issue, not automatically texture alpha.
- User prefers large coherent work batches and minimal Minecraft reinstall/retest cycles. CI can run after meaningful commits; request in-game testing at useful checkpoints, not every tiny change.
- Any single-letter user message means continue the current RenderCore work autonomously without asking for confirmation. Work autonomously where possible.

## 3. Known test machine

Windows 10 22H2; Intel i7-9750H; 32 GB RAM; NVIDIA GTX 1650 4 GB + Intel UHD 630; Prism Launcher; Java 21. Shader preference: MakeUp. Desired balance: restrained shadows/color grading, avoid unnecessary grass/water animation. Do not assume other GPUs/OS are the immediate target; keep capability detection and graceful fallback.

## 4. APIRender research and legal boundary

APIRender was investigated as a possible foundation:
- Java source is present in the source archive; native C/C++ engine source was NOT supplied.
- Native binaries seen: `dx12gl.dll`, `dx12gl_vk.dll`, `dx12gl_dx11.dll`. DLLs are binaries, not source.
- Java bootstrap observed: extracts runtime dependencies/DXC, selects backend DLL, copies it into the Minecraft instance's `dx12gl/`, sets LWJGL OpenGL library configuration and invokes native early init.
- JNI controls observed include adapter, mode, async/sync, FPS cap, frames ahead, upscaler, frame generation, latency and sharpness.
- Java world integration touches world rendering, Iris, camera matrices, coordinates, textures and additional render targets.
- Licensing caution: APIRender Java was identified as LGPL-3.0-only; bundled/vendor DLLs and FidelityFX components have separate terms. FidelityFX terms prohibit reverse engineering/decompilation/disassembly. Do not reverse engineer vendor DLLs or imply Java source access grants rights to native source/binaries. A request to the APIRender author for Java + native source/repository access was prepared; response unknown. Native integration depends on source/licensing clarity or an independently implemented backend.

## 5. Current native bootstrap — do not overclaim

Current branch has architectural preparation: `RendererApi`, `RendererCommandApi`, `NativeRendererBootstrap`, `NativeRendererBackend`, `RenderCoreProviderCatalog`, `RendererBackendProvider`, `RenderPipelineResolver`.

Config: `nativeRendererEnabled` (default false), `nativeRendererBackend` (default OPENGL), `nativeLibraryPath`. Bootstrap checks Windows x64, searches configured/local or packaged native library, validates a PE header, and prepares LWJGL's OpenGL library override.

It does NOT currently create a DX12 device, prove JNI initialization, or prove Minecraft world rendering executes natively on DX12. Native DLLs are not bundled as a working native backend. Never describe this as completed DX12 rendering. A genuine backend needs a documented ABI/command translation path, device/swapchain/resource lifecycle, synchronization, shader/resource compatibility and in-game proof.

## 6. Repository and Git workflow

- Repo: https://github.com/1vanBolt/render-mod
- Active branch: `rendercore-0.25.0-dev`
- Open PR #1: https://github.com/1vanBolt/render-mod/pull/1 (title: Rendercore 0.25.0 dev), base `main`, unmerged.
- Latest code branch head at 2026-12-29: `ef3ca4fec5fb0861f44113345a7a6f9444cf5238` (documentation-only follow-up after the code baseline `e482d0162ed8499adb30244c28c8492af2939744`).
- Source tree: `RenderCore-0.24.0-dev/`; original source archive retained in repo.
- Workflow: `.github/workflows/rendercore-build.yml`; Gradle 8.10.2, Java 21, `gradle build --no-daemon --stacktrace`, uploads `build/libs/*.jar` for 14 days.
- **Never modify `main` or merge PR #1 without explicit user approval and meaningful Minecraft testing.** Work on the active branch.
- Use GitHub tools to inspect/edit files. Read the full current file and relevant callers before editing. Never guess existing contents. Keep commits focused and descriptive.
- User does not want to manage Git manually; handle commits and CI checks directly where possible.

## 7. Implemented robustness work

These are committed code-audit fixes, not proof that the original FPS/stutter issue is solved.

### Temporal history/capture
- Split color/depth blits; added packed depth-stencil support for depth24-stencil8 and depth32f-stencil8.
- Unsupported/unknown depth formats fail closed rather than silently selecting an unsafe fallback.
- Capture failures release resources and stop repeated failing captures until reset; diagnostics include source/depth format and resolution.
- Projection hash changes invalidate history (FOV/zoom/projection changes).
- Missing/stale metadata, missing source target, dimension mismatch and failed capture invalidate tracker and GPU history.
- Temporal reconstruction restores previous draw-buffer state.
- Reprojection math tests cover inverse VP, conventional OpenGL depth and combined camera translation/rotation.
- Motion-vector/optical-flow shaders reject non-finite values.
- Motion thresholds use source-render-target pixels, not output pixels.

### GL state and allocation safety
- `CameraMotionVectorPass` and `OpticalFlowPass` save/restore `GL_DRAW_BUFFER` with framebuffer bindings to prevent leaking draw-buffer selection into Minecraft/Sodium/Iris.
- Spatial upscaler, temporal reconstruction, camera motion vectors and optical flow validate GL object/program/shader allocation IDs and fail safely.

### Resource lifecycle
- `GpuPassTimer` query pools are explicitly closed from `WorldRenderScaler.close()`, including temporal-only paths.
- `RenderCoreClientEvents.close()` releases diagnostic `RenderTargetProbe`, clears FrameLedger and resets diagnostic timing state.
- `GameRendererMixin` invokes that cleanup during renderer shutdown, before main renderer resources are closed.

These were concrete lifecycle/state correctness gaps or defensive hardening. They have not yet been shown to fix reported frame-time spikes.

## 8. Recent runtime evidence

User log showed:
- Header said `RenderCore 0.24.0-dev`, stack traces included `rendercore@0.25.0-dev` (likely cosmetic hardcoded version string; defer).
- `TemporalColorHistory.capture()` repeatedly hit `GL_INVALID_OPERATION (0x502)` during framebuffer copies.
- Temporal captures remained zero; frame generation NOT_READY.
- FSR1 + CAS spatial upscaling ran; measured costs approx. 0.51 ms EASU and 0.20 ms CAS in that session.
- Severe frame-time spikes; average FPS alone did not represent the problem.
Do not claim temporal capture is fixed in-game until a user test/log confirms successful captures.

## 9. CI state at handoff creation

Latest fully successful code commit: `0f09384857e272f53c94b0b568a3b86466a55cb3` (run #61, `52424248155`); the resilience-only follow-up `1c75ee80cccfdb7d8af7642c74d7586ff8e77860` passed run #62 (`52424486796`); artifact `rendercore-0.25.0-dev` uploaded, ID `18104128298`, SHA-256 `c795853a36d9a2dff40af82f6e6b44d599f9ef1847156a74517fb3460f200e4f`.
GitHub Actions run #36, ID `52419866932`: completed successfully; build and artifact upload passed. Runs #37 (`52420444794`, `6ab6107`) and #38 (`52420521451`, `3be2d3b`) also passed. CI proves compilation/artifact upload only, not Minecraft runtime, shaders, native DX12 or mod compatibility.

### Follow-up shutdown cleanup audit (2026-12-29)
- `WorldRenderScaler.close()` now attempts restoration separately and closes GPU timer queries, temporal color history, temporal reconstruction/motion passes, spatial upscaler and world target independently. A failure in one owner no longer skips the later owners.
- The close path resets active/fail-closed/logging flags and stale target references for safe repeated teardown.
- `GpuPassTimer` has one lifecycle owner: `WorldRenderScaler.close()`. Removed the redundant `GpuPassTimer.close()` call from `SpatialUpscaler.closeGlResources()`, avoiding duplicated ownership and preventing timer cleanup failure from aborting spatial GL-object deletion.
- Commits: `6ab6107782729ca6d3e9554d6395e48e4944ead7`, `3be2d3b06e7fcf6d500db18c20d9fc906a07fa27`.
- CI runs #37 (`52420444794`, commit `6ab6107`) and #38 (`52420521451`, commit `3be2d3b`) were queued/in progress at the time of this note; verify live Actions status before relying on them.
- Shutdown hook audit: `GameRendererMixin` injects at `GameRenderer.close()` HEAD. The mixin config declares the plugin in `rendercore.mixins.json`; `onLoad()` invokes native bootstrap before mixin application. No source-level evidence found that the close injection runs after the GL context is destroyed, but this still needs runtime verification on the actual client shutdown path.

## 10. Next development priorities

Inspect current source and callers before each change. Continue in this order:

1. Verify shutdown hook correctness: inspect exact `GameRendererMixin` injection point; confirm GL context remains valid and cleanup runs on render/client thread when `RenderCoreClientEvents.close()` releases the probe. Check shutdown/reload edge cases.
2. Audit lifecycle/context ownership: GL resources across renderer/world reload, duplicate close paths, context loss, allocations before GL context. Prefer idempotent close/reset.
3. Audit native bootstrap timing: confirm mixin/plugin invocation occurs before LWJGL OpenGL library initialization and before any GL call. Setting the property late cannot replace an already-loaded library.
4. Audit auxiliary render-pass state restoration: framebuffer, draw/read buffers, viewport, program, VAO, texture/sampler bindings, blend/depth/stencil and active texture. Avoid speculative rewrites.
5. Improve actionable diagnostics; keep logs bounded, distinguish unsupported capability from allocation/runtime failure, report fail-closed feature disablement.
6. Plan a deliberate in-game checkpoint after a coherent batch: OpenGL baseline, world rendering, Iris + MakeUp, FancyMenu/JEI input/UI, moving/sub-level visuals, then temporal features. Ask for one grouped test, not repeated installs.

Do not drift into unrelated optimization/cosmetic refactoring while correctness and backend feasibility remain unresolved.

## 11. Rules for the next session

- First read this file, `WORKING_BRANCH.md`, current PR head and latest CI. Live GitHub state wins if stale.
- State the current concrete task briefly, then continue autonomously.
- Make changes only for a specific code-level reason; read full affected files/callers/tests.
- Add tests only when they reliably test behavior. Do not add brittle tests that read Java source files as classpath resources.
- Inspect GitHub Actions after coherent commits; if failed, inspect logs and fix the real cause.
- Do not ask user to install every intermediate JAR. Batch runtime verification into checkpoints.
- Never claim a feature works merely because it compiles.
- Communicate in concise Russian; distinguish proven bugs from defensive hardening.
- Do not merge PR #1 or modify `main` without explicit approval.


## 12. Render-target swap audit — transparency pipeline finding (2026-12-29)

### Confirmed source-level behavior

- RenderCore's WorldRenderScaler.beginWorldPass() stores the current Minecraft.mainRenderTarget, then swaps Minecraft.mainRenderTarget to its lower-resolution worldTarget for the duration of GameRenderer.renderLevel(). It explicitly resizes only LevelRenderer.entityTarget() (the entity-outline target).
- In Minecraft 1.21.1, LevelRenderer.entityTarget() maps to the entity-outline framebuffer, not the general entity color target. The separate transparency pipeline exposes translucentTarget, itemEntityTarget, particlesTarget, weatherTarget and cloudsTarget.
- Vanilla LevelRenderer.initTransparency() constructs a PostChain using the then-current minecraft.getMainRenderTarget(), resizes the chain to window dimensions, and stores its five temporary targets.
- Vanilla PostChain stores its constructor's screen target in a final screenTarget field. The special minecraft:main identifier resolves to that stored reference, not dynamically to Minecraft.getMainRenderTarget().
- LevelRenderer.renderLevel() renders transparent geometry, particles, clouds and weather into those auxiliary targets and calls transparencyChain.process(). After processing it binds the current minecraft.getMainRenderTarget() again. Therefore, when RenderCore has swapped the main target, the transparency chain's captured main output and the currently swapped world target can diverge.
- Vanilla LevelRenderer.resize(width,height) resizes the transparency PostChain when it exists; RenderCore's per-frame target swap does not currently update/rebind that chain or its temporary targets.

### Entity-outline ordering clarification

The inspected 1.21.1 GameRenderer.render() calls GameRenderer.renderLevel(), then LevelRenderer.doEntityOutline(), then the optional full-screen post effect. RenderCore's endWorldPass() is attached to the return of GameRenderer.renderLevel(), so the scaled world is composited to the native output before doEntityOutline() blits the outline target to the screen. This explains why resizing only LevelRenderer.entityTarget() can be intentional: that target contains the entity-outline result, which is overlaid afterward at native resolution. The outline target is not a general entity color buffer.

### Impact / confidence

This is a HIGH-priority integration risk, conditional on the Fabulous/transparency PostChain being active. It is not yet a demonstrated in-game regression. In that mode, the vanilla transparency pipeline can continue targeting the original native-resolution RenderTarget while RenderCore expects the scaled worldTarget to contain the complete world image. Transparent terrain, particles, clouds and weather may therefore be composited outside the scaled world image or at mismatched dimensions, then be omitted/overwritten by RenderCore's final upscale. Confirm with a runtime test before calling it a user-visible bug.

Do not attempt a quick per-frame PostChain recreation. It owns GL resources and captures its screen target; a correct fix needs an explicit target lifecycle/integration strategy, preserving native-resolution GUI and avoiding repeated framebuffer reallocations. Investigate how Iris/Sodium replace or manage the Fabulous transparency path before choosing an implementation.

### Iris interaction

The inspected Iris 1.21.1-era source includes MixinDisableFabulousGraphics. When Iris shader support is enabled, it changes FABULOUS graphics mode back to FANCY during LevelRenderer resource reload/allChanged. This means the specific vanilla Fabulous transparency PostChain finding is normally bypassed while an Iris shader pack such as MakeUp is active. The finding still matters for RenderCore's standalone OpenGL path without Iris shaders, for shader-disabled sessions using Fabulous, and for other mods that enable/use the vanilla transparency chain. This does not establish that Iris's own shader targets are compatible with RenderCore's target swap; Iris owns a separate multi-pass pipeline and needs its own audit.

### Iris main-target integration audit (positive finding)

Inspected Iris source at commit f8d7bea2ab82d21737e7aa8e4b2fb3a429078106 (the 1.21.1-era LevelRenderer signature and Fabulous mixin were used):
- Iris MixinLevelRenderer prepares its pipeline at LevelRenderer.renderLevel HEAD, which occurs after RenderCore's GameRenderer.renderLevel HEAD target swap.
- IrisRenderingPipeline constructs its RenderTargets from Minecraft.getMainRenderTarget() and its beginLevelRendering() re-reads the current main target each frame.
- beginLevelRendering() passes current main width/height, depth texture ID, and Iris depth-buffer version into RenderTargets.resizeIfNeeded(). On a size change it recalculates begin/prepare/deferred/composite/final-pass sizes, custom images, and clear passes; on depth recreation it refreshes depth attachments.
- This is a promising compatibility point: Iris's own shader targets appear to follow the RenderCore worldTarget when it is active, rather than retaining only the original native main target. This is source-level evidence, not in-game proof. Continue auditing shadow passes, hand rendering, Distant Horizons, and final game color conversion; do not conclude all Iris paths are compatible from this one result.
- Iris's MixinDisableFabulousGraphics forces FABULOUS back to FANCY when Iris shader support is enabled, so the vanilla transparency PostChain risk above is usually bypassed while an Iris shader pack is active.

### Iris final color-space pass ordering risk

- Iris's MixinGameRenderer injects finalizeGameRendering at GameRenderer.renderLevel TAIL. IrisRenderingPipeline.finalizeGameRendering() runs ColorSpaceConverter.process() on Minecraft.getMainRenderTarget().
- Iris rebuilds its ColorSpaceConverter using the current main target width/height during beginLevelRendering(). Under RenderCore, that target is the scaled worldTarget.
- RenderCore currently calls endWorldPass() from GameRenderer.renderLevel RETURN. That RETURN and Iris's TAIL are both end-of-method injection points; their execution order must be verified rather than assumed. If RenderCore restores/upscales first, Iris may process the native-resolution output using a converter allocated for scaled dimensions. If Iris runs first, it processes the scaled target before RenderCore upscales.
- Default Iris color space is SRGB and both Iris converter implementations return early for SRGB, so this risk is conditional on a non-SRGB setting (DCI_P3, DISPLAY_P3, REC2020 or ADOBE_RGB). Treat as a medium-priority compatibility edge case, not a proven default-path bug.

### Sodium 0.8.15 main world-target path (positive finding)

Inspected the 1.21.1 tag mc1.21.1-0.8.15 (commit 8cd84c26d1c06a5816e9c6656945882a2e13f0a3):
- Sodium's LevelRendererMixin overwrites LevelRenderer.renderSectionLayer() and delegates terrain drawing to SodiumWorldRenderer.drawChunkLayer() inside RenderDevice.enterManagedCode()/exitManagedCode().
- SodiumWorldRenderer.drawChunkLayer() dispatches the current solid/cutout/translucent layer to RenderSectionManager. The inspected path does not independently bind a replacement Minecraft main framebuffer; it executes under the RenderType state established by LevelRenderer.
- This supports the expectation that RenderCore's active main-target swap is visible to Sodium's normal terrain draw path. It is not a full Sodium compatibility proof: inspect translucent/depth-copy paths, entity/block-entity rendering, clouds/weather, and mod callbacks that may bind separate targets.

### Sable sub-level rendering path (initial source audit)

Inspected Sable source revision ddc665e57b83abfeccce861f45530af7939ff2d9:
- Sodium path: Sable injects at SodiumWorldRenderer.drawChunkLayer TAIL, calls renderType.setupRenderState(), then renders sub-level section geometry through SubLevelRenderDispatcher.renderSectionLayer(), and clears the render type state afterward. This path inherits whichever render target the RenderType state binds; no separate Sable output framebuffer was evident in the inspected methods.
- Block-entity path: Sable injects into LevelRenderer.renderLevel before the globalBlockEntities loop and renders sub-level block entities through a VanillaSubLevelBlockEntityRenderer backed by the normal RenderBuffers and BlockEntityRenderDispatcher. This also appears to inherit the active LevelRenderer framebuffer rather than allocating its own output target.
- The Sodium LevelRendererMixin additionally overwrites isSectionCompiled() to query sub-level render data; this is a readiness/culling path, not a framebuffer path.
- No direct source-level proof yet explains the user's missing moving/sub-level visuals. Continue tracing sub-level render data, block-entity dispatcher, target binding at the injection point, and Create/Flywheel/Sable mixin ordering. Keep the known symptom classified as a moving-object/sub-level render-path issue, not a texture-alpha issue.

### Evidence references

- Minecraft 1.21.1 LevelRenderer mappings: https://mappings.dev/1.21.1/net/minecraft/client/renderer/LevelRenderer.html
- NeoForge 1.21.1 LevelRenderer API (target fields/getters and resize/initTransparency methods): https://aldak.netlify.app/javadoc/1.21.1-21.1.x/net/minecraft/client/renderer/levelrenderer
- Source inspection used for vanilla LevelRenderer.initTransparency(), LevelRenderer.renderLevel(), LevelRenderer.resize(), and PostChain.screenTarget/process/getRenderTarget(): https://github.com/Yeet-Masta/MCP-1.21/blob/d10c4f0e18a68975e9a540d54821303725c58f4b/src/main/java/net/minecraft/client/renderer/LevelRenderer.java and https://github.com/Yeet-Masta/MCP-1.21/blob/d10c4f0e18a68975e9a540d54821303725c58f4b/src/main/java/net/minecraft/client/renderer/PostChain.java
- RenderCore implementation reviewed: RenderCore-0.24.0-dev/src/main/java/dev/rendercore/engine/WorldRenderScaler.java, branch rendercore-0.25.0-dev.

### Next checks

1. Inspect exact 1.21.1 NeoForge/Minecraft source and verify the source snapshot's patch-level equivalence before coding.
2. Trace the vanilla transparency JSON passes and RenderStateShard target bindings.
3. Inspect Iris/Fabulous compatibility and determine whether Iris bypasses, replaces or mutates this PostChain.
4. Decide whether to integrate at the PostChain/RenderTarget abstraction level or temporarily gate only the incompatible path with a clearly logged native-resolution fallback.
5. Separately audit GameRenderer.renderLevel @RETURN: a thrown exception can skip the RETURN injection and leave the main target swapped. Verify a supported exception-safe Mixin wrapping option before changing it.
6. Continue Iris audit beyond the main target: shadow rendering, hand/translucent hand and DH integration. Verify Mixin ordering for Iris GameRenderer.renderLevel TAIL vs RenderCore RETURN, especially when Iris color space is not SRGB. The main gbuffer target path looks promising but is not yet runtime-verified.
7. Continue Sable audit from the actual sub-level render data and block-entity dispatcher, then check whether the Create/Aeronautics/Sable moving-object mixins share the same active target.


## 13. Vanilla post-chain target sizing and Fabulous fallback (2026-12-29)

### Exception-safe GameRenderer world-pass wrapper (2026-12-29)

- Replaced `GameRendererMixin`'s paired `@Inject(renderLevel HEAD/RETURN)` callbacks with MixinExtras `@WrapMethod(method = "renderLevel")`.
- NeoForge 21.1.265 supplies MixinExtras 0.5.5 through its Jar-in-Jar runtime dependency; the `Operation` API is `com.llamalad7.mixinextras.injector.wrapoperation.Operation`.
- The wrapper calls `beginWorldPass()`, then the original `renderLevel(DeltaTracker)`, and ends the pass in `finally`. Since the wrapper encloses the original method, internal `TAIL` callbacks (including Iris finalization) execute before RenderCore's compositor.
- Normal completion calls `endWorldPass()`. Exceptional completion calls `abortWorldPass()`: do not upscale a partial frame; restore the saved native main target, restore outline-chain dimensions, rebind the native target, and fail-close scaling for the session. Restoration substeps are isolated so an outline-resize failure cannot skip the native framebuffer bind.
- This closes the source-level gap where an exception inside `renderLevel()` could bypass a RETURN injection and leave `Minecraft.mainRenderTarget` pointing at RenderCore's off-screen world target.
- CI run #61 (`52424248155`) on commit `0f09384857e272f53c94b0b568a3b86466a55cb3` passed, confirming WrapMethod/MixinExtras compilation and smoke tests. Latest resilience-only follow-up commit `1c75ee80cccfdb7d8af7642c74d7586ff8e77860` is building in run #62 (`52424486796`) at handoff time.

### Entity-outline PostChain fix

- Minecraft 1.21.1's entity-outline post effect declares two full-sized targets, `swap` and `final`, and runs blur passes between them. LevelRenderer.entityTarget() is the `final` target.
- Previous RenderCore logic resized only entityTarget(), leaving the `swap` intermediate target at native resolution. This could make outline post-processing operate across mismatched dimensions.
- Added LevelRendererPostChainAccess and LevelRendererPostChainAccessor to expose LevelRenderer.entityEffect. WorldRenderScaler now calls entityEffect.resize(width,height), which resizes the complete PostChain full-sized target set; it falls back to resizing entityTarget() only if the chain is absent.
- Important GL detail: Minecraft RenderTarget.resize() ends by binding framebuffer 0. RenderCore now explicitly rebinds the native output after outline-chain resize on native/fallback/error paths. The scaled path subsequently binds worldTarget before drawing.

### Vanilla Fabulous transparency safety fallback

- The vanilla transparency PostChain is created with the current main RenderTarget as its screen target. Its passes resolve `minecraft:main` to concrete RenderTarget references at chain construction; swapping Minecraft.mainRenderTarget later does not rewrite those already-created pass references.
- The chain also owns full-sized targets for water/translucent/itemEntity/particles/clouds/weather/final. A naïve target swap would leave its output/input tied to the native output while RenderCore upscales worldTarget, risking lost or mismatched transparent content.
- Added access to LevelRenderer.transparencyChain. If that chain is active, RenderCore now keeps the world at native resolution for that frame/session path, updates the pipeline diagnostic to `NATIVE / VANILLA TRANSPARENCY CHAIN`, resizes the outline chain to native resolution, and logs one warning. This is a compatibility fallback, not a crash or a failed build.
- Iris with shader support forces Fabulous back to FANCY, so the vanilla transparency chain is normally absent while an Iris shader pack is active. This means the MakeUp/Iris route should not hit this specific fallback; verify with the installed Iris 1.8.14 beta at runtime.

### Sable / Flywheel follow-up source findings

- With Sodium loaded, Sable's `SubLevelRenderer` selects `SODIUM_REACHAROUND`; `ReachAroundSubLevelRenderDispatcher` extends `VanillaSubLevelRenderDispatcher`. The `FancySubLevelRenderDispatcher` path (whose `renderBlockEntities()` is TODO) is not the selected path in this configuration.
- Sable's block-entity path injects before LevelRenderer's global block-entity loop and uses `VanillaSubLevelBlockEntityRenderer` / the normal BlockEntityRenderDispatcher. Its Sodium section path injects at `SodiumWorldRenderer.drawChunkLayer` TAIL and draws sub-level sections under the active render-type state.
- Flywheel's `VisualizationManagerImpl.RenderDispatcherImpl.afterSubmitEntities()` calls the engine render from inside `LevelRenderer.renderLevel()`, so it is inside RenderCore's wrapped world pass. The inspected `EngineImpl.render()` does not bind a separate framebuffer; it draws through the current GL target. Its `GlStateTracker` restores VAO/VBO/program/active texture but does not touch framebuffer bindings.
- These findings make a simple main-target swap mismatch less likely as the cause of the reported missing Sable/Create moving visuals. No confirmed Sable/Flywheel framebuffer defect yet. Continue investigating custom shader/lighting state, render-type layer selection, and Create/Aeronautics visual callbacks.

### CI

- Latest source build: GitHub Actions run #58, ID `52423539265`, commit `4557c11bd83b7a24b53cd5af1b732e5310934a64`: SUCCESS, artifact uploaded.
- Run #56, ID `52423407779`, also succeeded for the complete transparency fallback and chain-accessor implementation. Earlier intermediate commits were also built; do not treat any transient intermediate run state as the final branch status.

### Next runtime checks

1. Open a world with RenderCore scale below 100%, Iris 1.8.14 beta + MakeUp active; verify Sodium/Iris G-buffer, transparent blocks, particles, entity outlines and first-person hand.
2. Disable Iris shader support, set vanilla graphics to Fabulous, and verify RenderCore logs the native transparency fallback rather than attempting scaled rendering.
3. Switch graphics back to Fancy and verify scaling reactivates without a world reload.
4. Check Sable moving/sub-level visuals and Create contraptions; no source-level framebuffer defect has yet been confirmed in Sable's inspected draw path.
5. The compatibility agent branch `agent/compatibility-audit` was still at base SHA `97752b3ef7c3c1623b09a858e192ada46b8e0ac5` at the last status check; no audit report commit was visible yet.


## 14. Distant Horizons 3.4.1 render-path audit (2026-12-29)

### Confirmed version/backend facts

- The user's target is Distant Horizons 3.4.1 on Minecraft 1.21.1 / NeoForge. The official 3.4.1 changelog states that raw OpenGL rendering was removed only for Minecraft 26.4; older Minecraft versions retain raw OpenGL. Therefore the 1.21.1 target remains on DH's native OpenGL renderer rather than the newer Blaze3D rendering path. Reference: https://modrinth.com/mod/distanthorizons/changelog?g=1.20.1&l=forge
- DH API 7.3.0 added render-definition overrides and explicit render entry points `IDhApiRenderProxy.renderLodPass(...)` and `renderVanillaFadePass(...)`. The API changelog lists these as new methods: https://modrinth.com/project/distanthorizonsapi/version/7.3.0
- The API Javadoc describes `DhApiBeforeRenderEvent` as firing before DH starts rendering and before it modifies GL state; `DhApiBeforeRenderPassEvent` fires immediately before an individual DH render pass, after DH has set up the GL state. References: https://distant-horizons-f74d0f.gitlab.io/com/seibel/distanthorizons/api/methods/events/abstractEvents/DhApiBeforeRenderEvent.html and https://distant-horizons-f74d0f.gitlab.io/com/seibel/distanthorizons/api/methods/events/abstractEvents/DhApiBeforeRenderPassEvent.html

### What this means for RenderCore

- DH is a distinct renderer with its own render-pass lifecycle and GL state setup. Its existence cannot be treated as ordinary vanilla chunk geometry automatically inheriting RenderCore's temporary `Minecraft.mainRenderTarget` swap.
- The API confirms DH can execute LOD rendering through explicit pass entry points, but the public API documentation alone does not establish the exact 3.4.1 call site/order relative to Minecraft 1.21.1 `GameRenderer.renderLevel()`, Iris callbacks, or RenderCore's `@WrapMethod`.
- The API documentation also does not establish whether DH 3.4.1 binds a private framebuffer, uses the currently bound draw framebuffer, or composites from an internal target at the point where its LOD pass is invoked.
- Consequently, no DH-specific framebuffer mixin, target redirection, or fallback has been added. Do not guess here: a wrong hook could break DH's independent opaque/transparent passes or Iris integration.

### Required next source/runtime investigation

1. Obtain the exact 3.4.1-1.21.1 source/archive or inspect the installed JAR's class signatures/bytecode without modifying vendor code; trace the call site for the opaque and transparent LOD passes.
2. Record the active draw/read FBO, viewport, draw buffer, and target dimensions immediately before and after each DH pass in a controlled diagnostic build. Do not add per-frame `glGet*` polling to normal production rendering.
3. Establish whether DH's pass is inside the RenderCore `renderLevel` wrapper and whether Iris changes the render definition or pass order in the user's Iris 1.8.14 beta setup.
4. Only then choose between target inheritance, an explicit DH integration hook, or a narrowly scoped native-resolution fallback.

### CI status at this handoff

- Latest documented branch head `011261a603aa4959912516fb2b92b008abd749bc` has a successful GitHub Actions build: run #64, ID `52424662524`, conclusion SUCCESS. Artifact `rendercore-0.25.0-dev` (303,400 bytes) is available until 2027-01-12. This is compilation/CI evidence only, not Minecraft runtime validation.


### DH API event evidence refinement

- The DH API Javadoc for `DhApiColorDepthTextureCreatedEvent` explicitly says it fires whenever DH recreates the color and depth textures it renders to; its event parameter reports previous/new texture dimensions. This confirms DH owns size-managed color/depth render resources, but does **not** by itself prove the final composite framebuffer is private or bypasses the currently bound Minecraft target. Reference: https://distant-horizons-f74d0f.gitlab.io/com/seibel/distanthorizons/api/methods/events/abstractEvents/DhApiColorDepthTextureCreatedEvent.html and https://distant-horizons-f74d0f.gitlab.io/com/seibel/distanthorizons/api/methods/events/abstractEvents/DhApiColorDepthTextureCreatedEvent.EventParam.html
- `DhApiAfterRenderEvent` documents that DH finishes cleaning up its OpenGL state and returns it to Minecraft defaults after the frame. This is useful as a safe post-pass observation point, but it does not certify target routing or that every GL state is restored correctly in every 3.4.1 path. Reference: https://distant-horizons-f74d0f.gitlab.io/com/seibel/distanthorizons/api/methods/events/abstractEvents/DhApiAfterRenderEvent.html
- Integration implication: a future optional diagnostic can observe DH's resize/pass lifecycle through reflection or a separately compiled optional API adapter. Do not bind RenderCore directly to DH's internal texture IDs, and do not assume the resize event exposes texture/FBO handles; its documented payload only exposes dimensions.


## 15. Independent review of compatibility-agent report (2026-12-29)

- Compatibility agent published `COMPATIBILITY_AUDIT.md` on separate branch `agent/compatibility-audit`, head `38f87181799d0e361cf4b9db88f0b19c65cbe7da`. The branch is exactly two commits ahead of its base `97752b3ef7c3c1623b09a858e192ada46b8e0ac5`; the compare endpoint confirms the only changed file is the new 436-line Markdown report. No Java files were changed. PR #2 remains open and is not merged.
- The report explicitly audits source folder `RenderCore-0.24.0-dev`, so treat it as a baseline compatibility review, not a fully refreshed review of every later 0.25.0-dev change.
- Important version delta: the report's pipeline diagram and Iris ordering discussion describe the older paired `renderLevel HEAD/RETURN` injections. The current 0.25.0-dev `GameRendererMixin` uses MixinExtras `@WrapMethod(method = "renderLevel")`; the original method (including its internal TAIL injections) completes before RenderCore calls `endWorldPass()`. This resolves the specific uncertainty about Iris TAIL versus RenderCore RETURN ordering at source level, but does not prove that every Iris finalization path is compatible at runtime.
- The report's central target-identity/dimension, depth/stencil, temporal camera-only motion, Veil framebuffer-stack, DH integration, moving/sub-level object and GUI runtime-test concerns remain relevant. Its DH and Sable/HBM/Aeronautics sections correctly mark missing authoritative source/runtime evidence rather than claiming confirmed defects.
- No new Java change is justified by the agent report alone. In particular, do not add a DH framebuffer redirect or Sable/Flywheel workaround without exact 3.4.1/installed-version source or controlled GL-state evidence.
- Follow-up priority: refresh the audit against current 0.25.0-dev, trace Iris shadow/hand/DH paths and Veil framebuffer-stack interactions, and obtain exact DH 3.4.1 and Sable/Aeronautics source or instrumented runtime evidence. Keep PR #1 unmerged until Minecraft testing; keep PR #2 separate and unmerged.


## 16. Shader-compositor depth/stencil preservation (2026-12-29)

- Audit found that the temporal and spatial shader compositors write the upscaled color image but do not write depth/stencil to the native output target. The direct GPU blit fallback already copied depth/stencil, so successful shader paths could leave the output target's depth/stencil attachments stale from a previous frame.
- After successful temporal/spatial compositing, `WorldRenderScaler.endWorldPass()` now copies depth from `worldTarget` to the output target using a depth framebuffer blit. It copies stencil only when both targets have stencil enabled.
- The helper validates dimensions, depth texture availability and framebuffer completeness, and preserves/restores read/draw framebuffer bindings, read/draw buffer selections and scissor state. A depth/stencil copy failure does not discard the already-composited color; it emits a warning limited to once per session.
- The warning limiter resets during renderer shutdown.
- Commits: `24152915dd71e72fba3a66d37ff5b72e325119c7` (`fix(render): preserve depth after shader upscaling`), `a16865f50f752651b7176be67f24c17347b3f777` (`fix(render): rate-limit depth preservation warnings`).
- CI run #70, ID `52425917064`, built head `a16865f50f752651b7176be67f24c17347b3f777`: SUCCESS. Artifact `rendercore-0.25.0-dev`, ID `18104438655`, 304,519 bytes, SHA-256 `5873b2db0e8cfc740a28372481d898d62e7c7e16be8227ad681da911bf99ab41`, expires 2027-01-12.
- This is build evidence only. Depth/stencil blit compatibility and actual visual correctness still need Minecraft runtime verification, especially with Iris/MakeUp and any modded output target whose depth/stencil formats differ.
- Next: continue source-level audit of Iris shadow/hand paths and Veil framebuffer-stack interactions; obtain exact DH 3.4.1 source or controlled runtime evidence before changing DH integration. Do not treat this defensive correctness fix as a proven fix for the user's reported FPS spikes.


## 17. Veil 4.6.0 framebuffer / first-person source audit (2026-12-29)

Exact source target inspected: FoundryMC/Veil branch `1.21`, whose `gradle.properties` identifies Veil `4.6.0`, Minecraft `1.21.1`, and NeoForge. This matches the user's Veil version target.

### FramebufferStack behavior

- `FramebufferStack.push()` snapshots the tracked viewport, read FBO ID and draw FBO ID. `pop()` restores the read/draw framebuffer bindings and viewport. It does not snapshot draw-buffer selection, read-buffer selection, scissor state, blend/depth/stencil state, program, VAO, or texture bindings.
- If the saved draw FBO equals the current `AdvancedFbo.getMainFramebuffer().getId()`, `pop()` delegates to `AdvancedFbo.unbind()` rather than binding the saved IDs. `AdvancedFbo.getMainFramebuffer()` is a memoized wrapper around a supplier that re-reads `Minecraft.getInstance().getMainRenderTarget()`; with RenderCore's temporary main-target swap, this comparison resolves against the currently active world target.
- Veil's `PipelineLevelRendererMixin` pushes around its entity section and pops later in the same `LevelRenderer.renderLevel()` call. Therefore this stack appears designed to restore the active RenderCore world target when that target is the saved main framebuffer. No direct source-level target bypass was found in this path.
- The limited state snapshot is a potential interaction surface if a Veil pass changes draw/read buffer selection or other GL state and fails to restore it independently. It is not proof of a leak or a RenderCore regression; do not add a broad state-reset workaround without a reproducer.

### Veil first-person renderer

- `PipelineGameRendererMixin` redirects the vanilla clear call to `VeilFirstPersonRenderer.bind(mask)`, then injects `unbind()` immediately after `GameRenderer.renderItemInHand(...)`.
- Veil creates a dedicated first-person AdvancedFbo at the dimensions of `AdvancedFbo.getMainFramebuffer()`, wraps the main target's color texture, and creates a depth attachment with a matching depth/stencil format. It temporarily installs that FBO as a wrapper on the current Minecraft main RenderTarget, then clears and binds it.
- On unbind, Veil removes the RenderTarget wrapper, draws/composites its lights and first-person post pipeline, then unbinds the AdvancedFbo. This entire sequence occurs inside `GameRenderer.renderLevel()`, so RenderCore's `@WrapMethod` compositor runs afterward. This ordering is structurally compatible with the scaled world target, but still needs runtime verification.
- Veil explicitly skips its separate first-person processing when Iris reports shaders loaded (and when panoramic mode is active). Thus MakeUp/Iris and no-Iris OpenGL use different Veil paths. Do not assume a Veil first-person FBO is active while MakeUp is running.
- Veil's `GameRenderer.close()` TAIL injection frees its first-person and bloom FBOs. RenderCore's shutdown cleanup should remain independent and must not assume ownership of Veil resources.

### Conclusion / next checks

- No confirmed Veil framebuffer-stack conflict with RenderCore's current main-target swap was found in the inspected source.
- Highest-value runtime checks remain: Iris + MakeUp first-person hand/held item, Veil lights/post-processing, then no-Iris OpenGL first-person rendering; verify no stale viewport/FBO and no framebuffer-stack imbalance warning.
- If a state leak is observed, instrument only the Veil push/pop boundaries in a diagnostic build and compare read/draw FBO, viewport, draw/read buffers and scissor state. Avoid production per-frame GL polling.
- Source files inspected: `FramebufferStack.java`, `AdvancedFbo.java`, `AdvancedFboImpl.java`, `PipelineGameRendererMixin.java`, `PipelineLevelRendererMixin.java`, `VeilFirstPersonRenderer.java`, `PipelineRenderTargetMixin.java`, and `FboStateTracker.java`.


### Veil FBO tracker interaction refinement

- Veil's preferred `GlStateManagerFboState` tracker is updated by a Mixin on `GlStateManager._glBindFramebuffer()`; it does not observe arbitrary raw LWJGL `glBindFramebuffer()` calls. Its fallback tracker queries raw GL state, but is used only if the GlStateManager tracker is unavailable.
- This initially looked like a possible stale-state interaction with RenderCore's raw GL compositor helpers. The relevant ordering narrows that risk: RenderCore binds its scaled world target through the Minecraft RenderTarget/GlStateManager path before entering the original `renderLevel()`; Veil's push/pop boundary is inside that original method; RenderCore's temporal/spatial compositor and depth/stencil copy run only after the original method returns and Veil's local stack has already popped.
- Therefore the inspected call order does not currently show RenderCore raw FBO binds occurring between Veil's stack push and pop. Treat tracker desynchronization as a future regression risk if a new RenderCore raw-FBO operation is ever moved inside the wrapped vanilla world-render interval, not as a current confirmed defect.


## 18. Depth-copy warning limiter follow-up (2026-12-29)

- A follow-up audit found that `warnedDepthCopyFailure` was reset inside `beginWorldPass()`, once per frame. That defeated the intended once-per-session warning limit: a persistent depth/stencil blit failure could still emit a warning every frame.
- Moved the reset to `WorldRenderScaler.close()`, alongside the other per-renderer-session diagnostic flags. The warning now remains rate-limited until renderer teardown.
- Commit: `4e7b0e87e0a0a35cd6e77caaf4f1841b26b0062b` (`fix(logging): keep depth-copy warning rate limit per session`).
- This is a confirmed logging/diagnostic bug, not evidence that depth copying itself fails or that the user's rendering issue is fixed. CI run #74 (`52426617769`) built commit `4e7b0e8` successfully and uploaded artifact `rendercore-0.25.0-dev` (ID `18105930609`, 304,474 bytes, SHA-256 `78e26139918d7216226ac809da169309af776532f07bfeb78e18caaa0a9554e5`, expires 2027-01-12). No Minecraft runtime test has been performed.


## 19. Compositor OpenGL error attribution audit (2026-12-29)

- The direct compositor and shader-path depth/stencil preservation used a single `glGetError()` after each blit. OpenGL errors are sticky and may have been raised by an earlier mod/render pass, so a stale error could be incorrectly blamed on the compositor and could make the direct fallback fail closed despite a successful color blit.
- Added a bounded error-drain helper. The compositor reports pre-existing errors separately, checks framebuffer setup errors before blitting, and collects queued errors after color/depth/stencil operations.
- Follow-up review identified a compatibility cost: `glGetError()` consumes the context-wide error queue shared by Minecraft and every mod. Even when errors are attributed correctly, routine polling can hide errors another renderer intended to inspect.
- **Current behavior:** temporal and direct-compositor `glGetError()` polling is now gated behind the existing `verboseDiagnostics` option (default `false`). Normal gameplay no longer consumes the shared GL error queue. When verbose diagnostics is explicitly enabled, polling is still intrusive and should be treated as a temporary diagnostic mode. Framebuffer completeness checks, nonzero allocation checks and explicit exception handling remain active regardless.
- Commits: `d89005ccc5f5ace746dd632d38d41b913bcd123e` (`fix: make temporal GL error polling opt-in`) and `964068ec8e87f07e3992cceaf3cbe6f235c4e6bc` (`fix: avoid consuming shared GL errors during normal rendering`).
- This improves error attribution and compatibility diagnostics; it does not prove that the user's previous `GL_INVALID_OPERATION` capture failure or frame-time spikes are resolved. CI run #77 (`52426900108`) built commit `b3328c6` successfully and uploaded artifact `rendercore-0.25.0-dev` (ID `18103419438`, 305,311 bytes, SHA-256 `bfd409bfe0ab66f1abfd84e08e5eab4bfa54b3a4aac94610a91d4713f5949419`, expires 2027-01-12). No Minecraft runtime test has been performed.

## 20. HBM / NTM compatibility audit baseline (2026-12-29)

HBM is now a first-class renderer compatibility target, not a generic smoke-test checkbox. The user's relevant 1.21.1 variants are mutually exclusive base-mod families; test each base with its matching Space addon, never mix the addons:

| Stack | Source/config version inspected | Key rendering path |
|---|---|---|
| **IN SCOPE: NTM: Decentralized Edition + NTM DE: Space** | DE 1.0.0-beta.16; Space 0.1.0-beta.6-hotfix, declared against DE beta.16 | 1.21.1 immediate BlockEntityRenderer bridge + custom HBM RenderType/shader pipelines; Space custom sky/planet renderer |

**Scope clarification (2026-12-29):** The user confirmed that their target HBM stack is Decentralized Edition + its DE Space addon only. NTM Continuum, Continuum Space, Golem Core and GemRender are out of scope. Any Continuum/Golem Core notes below are archival research only and must not drive RenderCore implementation or runtime testing.

### NTM: Decentralized Edition

- Inspected public source snapshot SecretAgent12/NTM-Decentralized-Edition at code-search revision afebcb6758512eb7782d76ff21f5145071bfa071. Its gradle.properties declares Minecraft 1.21.1, NeoForge 21.1.249, Flywheel 1.0.7-48, and mod version 1.0.0-beta.16. This is the user's known DE version; the user's current NeoForge 21.1.265 is newer than the source node's declared test version.
- BlockEntityRenderBridge adapts the 26.x extract/submit model into 1.21.1's immediate BlockEntityRenderer.render() call, using the supplied MultiBufferSource through ImmediateSubmitNodeCollector. This means HBM's custom block-entity geometry is submitted during the normal world render and should be inside RenderCore's renderLevel wrapper; no separate process or post-world framebuffer path was found in this bridge.
- RenderTypeFactory maps custom HBM pipelines to 1.21.1 RenderType composite state: shader, blend, depth test/write mask, culling, lightmap/overlay and output target. RenderSetup.Builder defaults to OutputTarget.MAIN_TARGET; several HBM particle paths can explicitly use particles/translucent targets. This makes the current RenderCore main-target swap the expected route for ordinary HBM machine/door geometry, but actual framebuffer routing still needs runtime verification.
- Doors are not ordinary cube models. RenderDoorGeneric submits OBJ/animated mesh parts and chooses cutout or translucent RenderTypes per DoorFrame; RenderBlastDoor uses cutout/no-cull types. Its translucent-cull pipeline combines SRC_ALPHA blending with an alpha-cutout threshold. entity.fsh implements the AlphaCutout discard uniform. Therefore door transparency needs separate checks for texture alpha, cutout threshold, blend state, shader selection, and target/depth behavior; it must not be diagnosed as a generic block texture problem.
- Under Iris, RenderTypeFactory.program() deliberately switches most HBM backport shaders to the nearest vanilla GameRenderer shader getter while a shader pack is active, because HBM's own 1.21.1 programs were previously invisible under packs. Tracer ribbons are an explicit exception. This fallback is an important path to test with Iris 1.8.14 beta + MakeUp, including doors, machine models, beams and particles.

### NTM DE: Space

- Inspected public source snapshot SecretAgent12/NTM-DE-Space-Addon at code-search revision 581759407e8ed30dfc632bee3eed842bd5875ce6. Its build properties declare Minecraft 1.21.1, NeoForge 21.1.249, addon version 0.1.0-beta.6-hotfix, and de_version=1.0.0-beta.16.
- SpaceSkies registers a CustomSkies.Renderer, extracts celestial/orbit state and draws during the level sky path. SkyDraws batches geometry and flushes through RenderSystem, ShaderInstance, VertexBuffer and direct GL_POINTS for point effects. Its work is not a normal block atlas draw; test the world-target swap, viewport/depth, shader-pack path and resource lifecycle in the actual sky pass.
- SkyDraws.GlState captures depth-test enable/function/write mask, blend enable/factors and culling. Its restore path sets color mask to all-true rather than restoring the previous color mask; this is a source-level state-boundary risk if a caller enters with a non-default mask. SpaceSkies.render() also deliberately restores a vanilla-like baseline after its sky pass (white shader color, blend off, depth/cull on, depth writes on). This is not yet a confirmed RenderCore conflict; verify under Iris and any shadow/alternate render pass before considering a compatibility shim.
- Space has its own SpaceShaders programs and SkyPipelines, plus custom planet atmosphere, black-hole, rings, lights, weather and cloud rendering. CloudLayer owns a cached VertexBuffer and draws through vanilla cloud RenderTypes. The DE Space project documents known Sodium limitations for extra cloud layers and shader-pack planet fog; keep those as addon limitations, not automatically RenderCore regressions.

### NTM - Continuum + NTM: Continuum Space — HISTORICAL / OUT OF SCOPE

The user confirmed that Continuum is not used. These source notes are retained only for historical reference; do not treat Continuum, Continuum Space, Golem Core or GemRender as target dependencies or compatibility requirements.

### Required HBM runtime matrix

1. DE beta.16 alone; then DE beta.16 + DE Space beta.6-hotfix. Repeat without RenderCore, with RenderCore spatial scaling, and with temporal reconstruction only after the capture path is stable.
2. Test the matched DE stack on OpenGL without shaders, then Iris 1.8.14 beta + MakeUp + Colorwheel. Record Colorwheel/Flywheel backend and compare indirect vs instancing if both are selectable. Keep the user's newer NeoForge/Sodium/Sable builds in the final test pass.
3. Door suite: generic/vault/airlock/sliding/blast doors, closed/opening/open/closing, every skin/texture family, cutout vs blended parts, and both sides of the model. Record whether ordinary blocks remain visible.
5. Machine suite: RBMK rods/control rods, turbines, chemical/assembly machines, multiblock OBJ bodies, beams, particles, explosions and dynamic lights. Repeat stationary and on Sable/Aeronautics moving sub-levels; specifically check non-physical visual elements such as wheels/cart separately from normal blocks.
6. Space suite: sky disc, stars, sun, planets, atmospheres, rings, city lights, black holes, weather/cloud layers, rockets/stations, Space machine renderers, oxygen/effect HUD, dimension transitions and resource reload. Check depth writes and color mask before/after sky rendering.

### User environment clarification (2026-12-29)

- The user confirms **Colorwheel is installed**. Therefore the primary shader-pack/Create test path is Iris + MakeUp + Colorwheel, not only Flywheel's vanilla fallback. Record the active Flywheel backend in logs/tests (indirect/instancing as configured); do not assume which backend is active merely from mod presence.
- Important nuance: MakeUp Ultra Fast is not in Colorwheel's current official shaderpack-supported list. Colorwheel's documentation describes a best-effort fallback mode for unsupported packs; third-party/community reports list MakeUp among packs tested in that mode. Treat MakeUp + Colorwheel as a required real-world compatibility test, not as guaranteed official shaderpack support. Compare Colorwheel fallback enabled/disabled if needed. Do not install Iris Flywheel Compat alongside Colorwheel; their mixins conflict.
- Colorwheel is a Flywheel backend integration for Iris, not a general replacement for RenderCore's world renderer. RenderCore must preserve its in-world draw path and shader/material state; Colorwheel's presence does not make the Flywheel path irrelevant.

### Current conclusion

- Source inspection confirms NTM DE and its Space addon use several nontrivial render paths that RenderCore must explicitly support. It does not yet prove a RenderCore/HBM incompatibility or fix the user's transparent doors / invisible moving visuals.
- No HBM-specific production code change has been made. The findings above are test requirements and source-level risk notes. Do not remove HBM DE, its Space addon, Flywheel, Create or Aeronautics to work around a renderer bug.
- In-scope source repositories: SecretAgent12/NTM-Decentralized-Edition and SecretAgent12/NTM-DE-Space-Addon.

## 21. GemRender / Golem Core / Sable integration audit — HISTORICAL / OUT OF SCOPE (2026-12-29)

Inspected the current public Warfactory-Official/Golem-Core source, including Visuals, GemBER, GemRender, GemVisual, SubLevels and the NeoForge Sable entry point. This is directly relevant to the Continuum + GemRender stack and gives reusable regression scenarios.

- Golem Core registers each GemBER as a GemRender/Flywheel BlockEntityVisualizer when the optional backend is available. The same GemBER remains the vanilla fallback. GemVisual owns the declared model only while its visual is healthy, has written instances, and is considered visible; on a RuntimeException it clears instances and returns ownership to vanilla. This is an intentional fallback design, so a missing machine should be diagnosed by checking whether the visual owns the block entity and whether its instance backend is actually drawing.
- GemBER.submit() has two paths: replay the full declared model when vanilla owns it, or replay only uninstanced/undeclared geometry when GemRender owns the declared model. This is another distinct rendering route from DE's BlockEntityRenderBridge.
- Sable's Golem Core NeoForge integration explicitly calls SableIntegration.setup(true): the NeoForge Sable build is expected to carry Flywheel visuals with its sub-levels. The Fabric path calls setup(false) because it does not embed those visuals. SubLevels.strandsInstancedVisuals() is designed to force vanilla replay only when a sub-level system cannot carry instanced visuals.
- Sub-level visibility and instancing are not identical: GemBER's visibility path uses SubLevels-aware world distance and avoids frustum-culling carried blocks; GemVisual's instanced path separately decides whether an instance should own a block. This boundary must be checked for off-screen machine models and Sable sub-levels. Do not assume a missing instance automatically means a missing vanilla render.
- GemRender's shader-pack ownership check is deliberate. Under a shader pack, it only considers instances drawable when the backend is a compatible non-fork backend; otherwise the vanilla renderer should own the model. The Continuum source's 1.21.1 node targets GemRender 0.2.1 / upstream Flywheel-era behavior, Iris 1.8.14 beta.1 and Sable 2.0.6. Test with and without Colorwheel / Iris Flywheel Compat rather than assuming that a working no-shader instancing path remains active under MakeUp.
- Relevant source files inspected: Golem Core src/main/java/dev/golem/core/render/Visuals.java, render/gem/GemBER.java, gemrender/GemRender.java, gemrender/GemVisual.java, world/SubLevels.java, and src/sable-neoforge/.../SableSetup.java plus src/sable/.../SableIntegration.java.

### Existing Golem Core regression scenarios to reuse

- SableShading: builds a stepped gold deck, screenshots it in the world, assembles it into a Sable sub-level and screenshots again; compares with GemRender enabled/disabled. The report it covers is per-face shading loss on Sable sub-level blocks.
- GemViewBobbing: films an HBM centrifuge beside a stone pillar while walking with view bobbing on/off; machine height must remain stable against the pillar.
- GemRenderMaterials: compares every machine's instanced output against the vanilla fallback with the Flywheel backend switched off, including cutout, no-cull cutout, solid, translucent and emissive materials.
- Gh46ShaderPacks: tests HBM machines and their shadows under Iris shader packs, including the distinction between compatible Flywheel backend ownership and vanilla fallback.
- Gh262OculusCull: checks frustum culling with Iris/Oculus installed but no shader pack.
- These scenarios are upstream test assets, not proof that the current user's modpack passes them. Reuse their intent and compare baseline vs RenderCore; do not copy their output claims as RenderCore evidence.

### Added RenderCore test requirements

1. Run SableShading baseline with GemRender on/off, then repeat with RenderCore disabled/enabled at the same camera and scale. Compare per-face shading and world-space position.
2. Run GemViewBobbing baseline and RenderCore; keep the pillar as a fixed reference.
3. Run GemRenderMaterials and record backend, visual ownership, replayed/skipped counts and screenshots for both paths. Under Iris/MakeUp, explicitly record whether GemRender owns instances or vanilla fallback draws them.
4. Repeat machine and moving-sub-level tests with DE's Flywheel/Aeronautics path and Continuum's GemRender path; they are not interchangeable.
5. For all tests, separately track ordinary block geometry, block entities, declared Gem parts, undeclared custom geometry, and Sable/Aeronautics visuals such as wheels/cart. A failure in one category must not be reported as a general HBM rendering failure.

Conclusion: the upstream architecture has explicit fallback and Sable integration, but these paths are complex enough to require dedicated runtime comparisons. No RenderCore production code change has been made from this audit.

## 22. Continuum Space / Golem Core sky hook audit — HISTORICAL / OUT OF SCOPE (2026-12-29)

- Inspected NTM-Continuum-Space source classes OrbitSky, WarSky, SpaceSkies, SpaceClouds and SpaceClient, plus Golem Core Sky, Skyboxes, MixinSkyRender, Passes and SkyShaders.
- Continuum Space does not use the DE Space addon's SpaceSkies/SkyDraws implementation. It registers skyboxes through Golem Core's Skyboxes.SKYBOXES and world modifiers through Skies.MODIFIERS. OrbitSky and WarSky implement Skyboxes.Skybox; they draw through Golem Core's Sky API.
- On Minecraft 1.21.1, Golem Core's MixinSkyRender hooks LevelRenderer.renderSky at the celestial and after-sky seams. These seams execute inside GameRenderer.renderLevel(), so RenderCore's current @WrapMethod(renderLevel) encloses them. No separate window, second process or post-render capture path was found.
- Golem Core Sky uses RenderType/BufferUploader-style immediate draws for the 1.21.1 node; custom shader quads route through Golem Core SkyShaders. The modern Passes implementation resolves outputColor/outputDepth from Minecraft.getMainRenderTarget(), while the pre-26.1 branch uses the RenderType draw path. This is consistent with the RenderCore main-target swap design, but verify the exact 1.21.1 runtime binding rather than assuming it.
- Skyboxes.celestial() and afterSky() wrap addon callbacks in try/finally and call Sky.end(). On the 1.21.1 path Sky.end() resets shader color to white and disables blending; it does not save/restore every GL state. The API intentionally models vanilla sky drawing (no depth test/write, no fog), so validate blend/cull/texture state with Iris and MakeUp.
- Continuum Space's cloud system uses Golem Core's Clouds/CloudRendering hooks and has its own harness query ntmspace_clouds. This differs from DE Space's cached CloudLayer VertexBuffer path. Test both separately with Sodium, DH and Iris.
- Continuum Space also registers a broad set of GemBER machine renderers through ForkClient and the shared HBM HbmBlockEntityRenderers.regGem API. These inherit the GemRender/Sable behavior described in section 21.
- Conclusion: the Continuum Space sky path is source-level inside the normal world render wrapper and appears compatible with the target-swap architecture; no direct RenderCore defect is proven. Its custom sky shaders, cloud hooks, fog modifiers and machine renderers remain runtime test requirements.

## 23. NTM DE upstream compatibility notes relevant to the user's modpack (2026-12-29)

**Active target:** NTM Decentralized Edition + NTM DE: Space only. Continuum, Continuum Space, Golem Core and GemRender are explicitly excluded.

Inspected NTM-Decentralized-Edition docs/compatibility.md at the same public source snapshot as section 20.

- NTM DE explicitly lists Create: Aeronautics / Sable as supported and says machines, cables, pipes and multiblocks work on physics builds.
- NTM DE's shader documentation requires Iris 1.8.14+ with Sodium 0.8.x and recommends Colorwheel because Flywheel turns itself off under shader packs without a compatible backend. Without Colorwheel, machines should still appear through the slower vanilla renderer; a large base can lose substantial FPS. When Colorwheel works, its backend is reported as colorwheel:indirect. For unsupported packs it may stay off or require its fallback mode.
- NTM DE also documents shader-pack limitations: some effects lose fade/no-fog behavior and bullet tracers fall back to simple boxes. These are upstream shader integration limitations, not automatically RenderCore defects.


## 24. Distant Horizons 3.4.1 / OpenGL boundary audit (2026-12-29)

- The user's target is DH 3.4.1 for Minecraft 1.21.1. The official 3.4.1 changelog says raw OpenGL rendering was removed only for Minecraft 26.4; older versions, including 1.21.1, still use raw OpenGL. DH introduced a Blaze3D rendering backend in 3.1.0, but its own changelog says the rendering engine can only be set to OPEN_GL on MC 1.21.10 and older. Therefore the user's 1.21.1 build cannot select the newer Blaze3D route and remains an OpenGL integration target. DH 3.4.0 added Iris multi-backend support, which is a separate shader integration capability, not a replacement for the raw OpenGL calls on 1.21.1. References: https://modrinth.com/mod/distanthorizons/version/3.4.1-1.21.1 ; https://modrinth.com/mod/distanthorizons/version/3.4.0-1.21.1 ; https://modrinth.com/mod/distanthorizons/version/3.1.0-b-1.21.1.
- The exact GitLab tag 3.4.1 source archive/tree could not be retrieved in this audit environment. Do not claim exact hook order, framebuffer ownership, or whether the DH LOD pass is inside GameRenderer.renderLevel until that source is inspected.
- This is a first-class future native-backend qualification target: DH's 1.21.1 path issues raw OpenGL independently of Minecraft's normal RenderType path. A replacement OpenGL command API must cover the DH calls too, including its resource lifecycle and any worker/shared-context upload path; testing only vanilla/Sodium calls is insufficient.
- For the current OpenGL scaler, the key unresolved question is the DH LOD pass boundary: whether it follows Minecraft.getMainRenderTarget() during RenderCore's temporary swap, binds a private framebuffer, or renders after the wrapped world pass. Verify the exact DH 3.4.1 source before adding a compatibility shim.
- Runtime matrix once source audit is complete: DH off/on; Iris/MakeUp off/on; RenderCore off/on; compare LOD depth/occlusion at vanilla border, transparent terrain and sky; test window resize, world unload/reload and DH renderer shutdown. Record framebuffer, viewport, draw/read buffer and depth state at DH pass entry/exit in a diagnostic-only build, not with permanent per-frame GL polling.
- No DH-specific production code change has been made. The findings above establish the OpenGL requirement and the exact source/runtime questions still open.


## 25. RenderCore 0.26 — Renderer Core milestone (2026-12-29)

The project is shifting from isolated hardening patches to a coherent renderer-core milestone. The detailed milestone contract is in `RENDERCORE_0.26_MILESTONE.md`.

- Primary outcome: predictable OpenGL pass ownership, target lifecycle, color/depth correctness and compatibility diagnostics, with native-resolution UI preserved.
- Active target stack: Minecraft 1.21.1 / NeoForge 21.1.265; Sodium 0.8.15; Iris 1.8.14 beta + MakeUp + Colorwheel; NTM DE beta.16 + matching DE Space beta.6-hotfix; Create/Aeronautics/Flywheel/Sable; DH 3.4.1; FancyMenu and JEI.
- Continuum, Continuum Space, Golem Core and GemRender are out of scope.
- Do not claim DX12 execution from a library override. APIRender native engine source remains unavailable; native implementation needs a documented ABI and lawful source/implementation path.
- Runtime qualification remains mandatory. Source audits and successful CI builds are not proof of in-game compatibility.

## 26. Scaled depth attachment resolve — implementation added, runtime unverified (2026-12-29)

### Problem

The world color compositor scales a lower-resolution world target into the native output. The previous depth/stencil preservation path used `glBlitFramebuffer` with different source and destination dimensions. OpenGL requires equal rectangle dimensions for depth/stencil blits, so this path is invalid when render scaling is active. Color can still appear correct while native output depth remains stale.

### Change

- Added `DepthAttachmentUpscaler`, a dedicated OpenGL 3.3 fullscreen pass that samples the source depth texture using nearest source-texel selection and writes `gl_FragDepth` into the native output depth attachment.
- The pass saves/restores its modified framebuffer, draw-buffer, viewport, shader, VAO, texture/sampler, depth-test/function/write-mask, color-mask and capability state.
- It disables polygon offset during the resolve to avoid perturbing copied depth values.
- Equal-resolution depth/stencil copies continue to use framebuffer blits.
- Scaled stencil is explicitly not copied: portable OpenGL 3.3 fragment shaders cannot write arbitrary stencil values. RenderCore emits a bounded warning when both targets have stencil and dimensions differ; it does not issue the invalid scaled stencil blit.
- Resolve resources are released through `WorldRenderScaler.close()`.

### Evidence / caveats

- Code commits: `52dadf7` (depth resolve pass), `45e1674` (shader), `24cf88a` (scaled depth integration), `0b97b24` (polygon-offset isolation), `0fa5076` (centralize depth handling for shader and direct-blit compositors), `c504c8a` (preserve depth range and avoid changing draw-buffer routing), `234dc31` (force non-comparison sampling on the depth sampler).
- CI #100 built the branch head `3636b36` successfully (artifact SHA-256 `6276183dcb455a3a172e5304551eac1a6062a02bc7cd87f6d30d394270e04c5a`). A follow-up GL-state hardening commit was added afterward; it requires its own CI result. Minecraft runtime behavior remains unverified.
- The shader performs nearest depth resampling; it does not reconstruct missing geometry or provide a true high-resolution depth buffer. Stencil-dependent downstream effects may remain limited at scaled resolution.
- Temporal history capture uses the scaled source target and is a separate path; this change does not claim to fix the earlier temporal capture GL_INVALID_OPERATION report.

### Follow-up review

- The direct linear color fallback previously contained its own depth/stencil blits, which would still have attempted an invalid scaled depth blit. That duplicate path was removed; all successful compositor paths now call the same `copyDepthStencilAttachments()` routine.
- The scaled shader resolve does not modify draw-buffer routing. It writes only `gl_FragDepth` while color writes are masked, avoiding accidental changes to MRT draw-buffer state on a framebuffer left bound by another mod.
- The resolve temporarily sets depth range to [0, 1] and restores the previous range, so custom depth-range state does not remap copied values.
- The dedicated sampler explicitly disables depth comparison; the shader reads raw depth values rather than comparison results.
- These follow-up commits are newer than CI #96. They still require a fresh CI build and Minecraft runtime test.


## 27. Depth resolve multisample-coverage isolation (2026-12-29)

- Hardened `DepthAttachmentUpscaler` against inherited multisample coverage state. `GL_SAMPLE_ALPHA_TO_COVERAGE`, `GL_SAMPLE_COVERAGE`, and `GL_SAMPLE_MASK` are now disabled for the fullscreen depth resolve and their enable states are captured/restored with the rest of the pass state.
- Rationale: even with `GL_DEPTH_FUNC=GL_ALWAYS`, inherited sample-coverage state can suppress destination fragments on multisampled paths. The resolve must write every destination pixel deterministically.
- Commit: `9ed1872` (`Isolate depth resolve from multisample coverage state`).
- This is a defensive state-isolation fix; the current Minecraft MainTarget is not assumed to be multisampled. Await CI for the new head and verify in-game when the next runtime test is available.


## 28. Fullscreen pass sample-coverage isolation (2026-12-29)

- Extended the depth-resolve hardening to every RenderCore fullscreen compositor that writes color or generated motion data:
  - `SpatialUpscaler`
  - `TemporalReconstruction`
  - `CameraMotionVectorPass`
  - `OpticalFlowPass`
- These passes now disable inherited polygon-offset fill and multisample coverage controls (`GL_SAMPLE_ALPHA_TO_COVERAGE`, `GL_SAMPLE_COVERAGE`, `GL_SAMPLE_MASK`) while drawing, then restore their exact prior enable states.
- Rationale: sample coverage/masks can suppress fullscreen fragments even when the pass has disabled depth testing and blending. This can leave holes or stale pixels in compositor outputs if another renderer leaves those states enabled. The current Minecraft targets are not assumed to be multisampled; this is defensive isolation at mod boundaries.
- Commits: `e362902` (spatial), `5d98e34` (temporal reconstruction), `761aaec` (camera motion vectors), `941c043` (optical flow).
- CI #102 successfully built the prior depth-only coverage isolation commit `d153aa0`; these four follow-up code changes require a fresh CI result. No Minecraft runtime validation has been performed.


## 29. Temporal history invalidation on render-pass recovery (2026-12-29)

- Added a public `TemporalInputMonitor.invalidateHistory(reason)` boundary that clears both GPU color/depth history validity and camera metadata tracking.
- Invoke it when world scaling loses its output target, when target setup fails, when the wrapped world render exits exceptionally, when an interrupted target swap is recovered on the next frame, and when any compositor fails.
- This prevents the temporal reconstruction path from pairing a stale captured image with camera metadata from a different or incomplete world pass after fail-closed/recovery transitions.
- GPU allocations are retained; only history validity and metadata are reset, so the next successful frames warm up a new pair without reallocating the history pool.
- Commits: `f81f356` (public invalidation boundary), `15afb59` (failure/abort integration), `14e1ac7` (recovery and compositor-failure integration).
- Build/runtime status: latest code requires a fresh CI build; no Minecraft runtime validation has been performed.


## 30. Temporal monitor shutdown lifecycle (2026-12-29)

- Added `TemporalInputMonitor.close()` to clear the camera metadata tracker and reset per-session diagnostic/capability flags before the Minecraft render context is destroyed.
- Wired it into `RenderCoreClientEvents.close()`, alongside the existing target-probe release and frame-ledger reset. `WorldRenderScaler.close()` continues to own and release the temporal GPU history/reconstruction resources.
- This separates CPU-side monitor/session state from GPU-resource ownership and prevents stale camera samples or one-time capability-log flags surviving a renderer teardown/reinitialization.
- Commits: `3aa534a` (monitor reset), `3b15298` (shutdown wiring).
- Build/runtime status: latest code requires a fresh CI build; no Minecraft runtime validation has been performed.


## 31. Preserve target recovery handle after failed restoration (2026-12-29)

- Hardened `WorldRenderScaler` exceptional-exit recovery: `frameOutputTarget` is no longer unconditionally cleared when restoring Minecraft's native target reference or binding its framebuffer fails.
- A failed restoration now retains the original native-target handle so the next world frame or `GameRenderer.close()` can retry before the scaled target is destroyed.
- The next `beginWorldPass()` also clears stale recovery handles when Minecraft already points to a different/non-scaled main target, while still invalidating temporal history when it actually recovers a leaked world-target swap.
- This closes a teardown hazard where an exceptional compositor/renderer exit could leave Minecraft referencing `worldTarget`, after which shutdown might destroy that target while it remained installed as the main target.
- Commits: `7a61865` (retain handle across failure), `1b07d4f` (missing-output guard).
- Build/runtime status: latest code requires a fresh CI build; no Minecraft runtime validation has been performed.


### 31a. Setup-failure recovery handle

- Applied the same retained-native-target rule to `failAndRestore()`. A failure while the newly swapped world target is being bound can occur after Minecraft's main-target reference has changed; if restoration then also fails, the original output handle must survive for shutdown/next-frame retry.
- Commit: `6242675`.
- This is a follow-up to section 31, not a separate runtime claim.


### 31b. Recovery before native-mode early returns

- Moved pending target recovery to the very start of `beginWorldPass()`, before disabled/native-mode and other early-return branches.
- Previously, if a compositor/renderer failure retained the native-target recovery handle and the user switched RenderCore to native or disabled it before the next frame, the early return could bypass recovery and continue with the scaled target still installed.
- The new `recoverPendingMainTarget()` retries restoration/binding first, clears stale handles only after the main target is known to be native/replaced, and blocks further scaler setup if recovery itself fails.
- Commit: `262bfe3`.
- Build/runtime status: latest code requires a fresh CI build; no Minecraft runtime validation has been performed.


### 31c. Shutdown must not delete an installed main target

- `WorldRenderScaler.close()` now retries the native framebuffer bind even if Minecraft's main-target Java reference was already restored by a partial recovery.
- Before deleting `worldTarget` buffers, shutdown verifies that Minecraft no longer holds that object as its main render target. If restoration cannot be completed, the GL buffers are intentionally left for context teardown instead of deleting a framebuffer still referenced by Minecraft.
- This is a fail-safe leak-at-shutdown rather than a dangling render-target reference/use-after-delete.
- Commit: `4d2c3cf`.


- Shutdown follow-up (`b3e814d`): retry the saved framebuffer bind only when Minecraft still references that saved target. If another system has replaced the main target, shutdown no longer binds an obsolete FBO merely because a stale recovery handle remains.

## 32. Restore temporal output FBO draw-buffer selection (2026-12-29)

- `TemporalReconstruction.GlState` now preserves the draw-buffer selection belonging to the temporal output framebuffer itself, in addition to the draw-buffer selection of the framebuffer that was bound before the pass.
- The temporal resolve explicitly selects `GL_COLOR_ATTACHMENT0`. Because draw-buffer selection is persistent framebuffer-object state, restoring only the previously bound FBO left the output FBO mutated when the two FBOs differed.
- The state guard now captures the output FBO and its prior `GL_DRAW_BUFFER`, restores that selection while the output FBO is rebound, then restores the caller's original draw FBO and draw-buffer selection.
- This is a targeted OpenGL state-isolation fix; it does not claim that every modded framebuffer uses a non-default draw buffer, nor that runtime compatibility has been verified.
- Commit: `76f6681`.
- Build status: CI run #122 is queued for this commit. Minecraft runtime validation remains outstanding.


## 33. OpenGL state-guard constructor and restoration hardening (2026-12-29)

- Fixed the F1 snapshot-construction gap: every GlState constructor that temporarily switches active texture units now restores the caller's active unit in a local finally, even if a texture/sampler/state query throws before the guard is constructed.
- Applied to DepthAttachmentUpscaler, SpatialUpscaler, TemporalReconstruction, CameraMotionVectorPass, and OpticalFlowPass.
- Fixed the F3 sequential-restoration gap in those five fullscreen-pass guards. Each restoration action is attempted independently; the first RuntimeException is rethrown after cleanup and subsequent failures are attached as suppressed exceptions.
- Added shared GlStateRestore utility. It does not swallow failures and does not claim to recover from a lost GL context or JVM-level errors.
- F2 remains an explicit world-render target/viewport ownership contract: RenderCore intentionally hands off to its world target and returns to Minecraft's native target. Arbitrary caller-owned entry FBO/viewport preservation is not added because blindly restoring it could undo the intended world-pass output handoff.
- Source-level change only. CI and Minecraft runtime validation are required before treating the fix as verified.


## 34. Exception-safe temporal target allocation state capture (2026-12-29)

- Follow-up review found the same active-texture snapshot hazard outside the GlState constructors: camera-motion and optical-flow target allocation switched to texture unit 0 and queried its binding before entering the allocation try/finally.
- If that GL query failed, the active texture unit could remain changed. The capture now has its own try/finally, and allocation explicitly reselects unit 0 only after the snapshot is safely complete.
- Allocation cleanup now attempts texture-binding restoration, active-unit restoration, draw-framebuffer restoration, and GL error validation independently through GlStateRestore; a failed restoration is preserved and later failures are attached as suppressed exceptions.
- This is defensive exception-safety hardening, not evidence of an observed in-game state leak. CI and Minecraft runtime validation are required.
- Commits: 03b6316 (camera motion-vector allocation), 9cf90a0 (optical-flow allocation).


## 35. Failure-isolated GL resource teardown (2026-12-29)

- Added `GlResourceCleanup`, a small best-effort cleanup sequencer. It attempts every registered release, preserves the first runtime failure, and attaches later failures as suppressed exceptions.
- Applied it to the owned GL objects in DepthAttachmentUpscaler, SpatialUpscaler, TemporalReconstruction, CameraMotionVectorPass, OpticalFlowPass, TemporalColorHistory and GpuPassTimer query pools.
- Resource IDs/references and dimensions are cleared before issuing GL deletion calls. A failed deletion therefore cannot leave stale IDs in static owners that might be reused after a renderer/resource reload.
- Temporal reconstruction now closes camera-motion and optical-flow child passes independently, even if its own program/sampler cleanup fails.
- GPU query-pool cleanup attempts every query deletion and resets timer state even when one deletion reports a failure.
- Added dependency-free `GlResourceCleanupSmokeTest` for all-actions-attempted, exception aggregation and success paths.
- This hardens exceptional teardown/reload behavior; it does not prove that the client currently hits a deletion failure or that shutdown is runtime-tested.
- Relevant commits: `0f0cb2a` (cleanup helper), `f047acd` / `8a4e499` (motion/flow passes), `e5ddac2` / `56c9126` / `3c8ebea` (temporal/spatial/depth passes), `9f1b675` / `463ebb1` / `e956cb0` / `a2a449d` (history, query pools and child teardown), `bfca9e4` (smoke test).
- CI status: pending for this batch. Minecraft runtime validation remains outstanding.


### 35a. GPU timing failure-path cleanup

- The GPU timing subsystem's normal shutdown now closes every query pool independently and resets its session state even when one query deletion fails.
- The runtime failure-disable path also attempts every pool cleanup and attaches cleanup failures to the original timing failure instead of replacing it or aborting the remaining pools.
- This is part of the same teardown-hardening batch; it does not change rendering output or enable GPU timing by default.
- Commit: `350e350`.


### 35b. Preserve fail-closed state during failure cleanup

- Review of the new shared teardown path caught an important distinction: the same private GL-resource cleanup routines are used both by explicit renderer shutdown and by runtime failure handlers.
- Resetting the feature's `failed` flag inside the shared cleanup routine would accidentally re-enable retries after a shader/allocation failure. That would defeat the existing fail-closed behavior and could cause repeated work/logging every frame.
- Moved session-state resets to the explicit `close()` entry points. Failure-path cleanup now releases/forgets GL object IDs while preserving the original failure status; explicit close resets the state in `finally`.
- Applied to depth attachment, spatial, temporal reconstruction, camera-motion and optical-flow passes.
- This is a source-review correction made before accepting the cleanup batch; it is not an in-game observed regression.
- Commits: `30e54d2`, `9386ba3`, `8fb8bac`, `0834ddc`, `3cf95b0`, `f27b69c`, `e63940d`.


## 36. Temporal history capture and reallocation failure safety (2026-12-29)

- Temporal history capture now restores read-FBO/read-buffer and draw-FBO/draw-buffer groups independently. A failure restoring the read side no longer prevents an attempt to restore the draw side.
- Scissor and framebuffer-sRGB restoration are also attempted independently, and a GPU timer-end failure cannot prevent the remaining GL state restoration attempts.
- Incomplete source or destination history FBOs now enter the normal failure path rather than returning from inside the capture try block. This guarantees the capture is marked fail-closed and owned history resources are released after state restoration.
- Texture-format probing and history allocation snapshot texture-unit state transactionally. If the texture binding query fails after switching to unit 0, the active texture unit is still restored.
- Reallocation now captures the prior framebuffer/texture state before releasing the previous allocation, and runs cleanup inside the guarded transaction. If old-resource deletion fails, framebuffer and texture state restoration is still attempted before allocation exits.
- If the previously bound texture belongs to the history allocation being replaced, restoration binds texture 0 rather than attempting to resurrect a deleted GL name.
- Resource IDs are cleared before deletion by the existing failure-isolated teardown helper. No CPU readback or rendering-path behavior was added.
- This is defensive source-level exception-safety work. CI verifies compilation only; no Minecraft runtime test has been performed.
- Commits: `0fcfb04` (capture/query/allocation restore hardening), `f7e8093` (failure cleanup and independent FBO restoration), `ffcebf2` / `8073fae` (transactional reallocation teardown and texture-binding restoration correction).
- CI: pending for the latest commit at the time of this note.


## 37. Failure-isolated compositor framebuffer restoration

A follow-up source audit found that the direct linear compositor fallback and the native depth/stencil preservation pass still restored read/draw framebuffer state through one sequential finally block. If restoring the read framebuffer threw, the draw framebuffer and scissor state were never attempted.

Both paths now use the shared GlStateRestore sequencer. Read-FBO/read-buffer restoration, draw-FBO/draw-buffer restoration, and scissor enable restoration are independent actions; a failure in one no longer skips the remaining cleanup attempts. The original state values and FBO-specific buffer selections are preserved.

This is defensive GL-state hardening, not a claim that a runtime leak was reproduced. CI must validate the commit; in-game verification remains outstanding.


## 38. Preserve the original depth-resolve failure during cleanup

- Source review found that `DepthAttachmentUpscaler.copyScaledDepth()` caught a shader/GL/runtime failure and then called `closeGlResources()` directly inside the catch block.
- The shared cleanup helper deliberately rethrows aggregated deletion failures. If cleanup itself failed, that secondary exception could escape the pass and replace the original depth-resolve failure, bypassing the intended `false` fallback result and obscuring the primary cause.
- The failure handler now treats teardown as best-effort, attaches any cleanup exception as suppressed to the original failure, logs the original failure, and returns `false`. The pass remains fail-closed until explicit close/reinitialization.
- This is an exception-path correction found by source inspection; it does not claim a reproduced driver failure. CI compilation and Minecraft runtime validation are still required.
- Commit: `796dfd3`.


### 38a. Apply primary-failure preservation to every compositor fallback

- Extended the same correction to SpatialUpscaler, TemporalReconstruction, CameraMotionVectorPass and OpticalFlowPass. Their render-failure handlers previously called the shared cleanup helper directly; a cleanup exception could escape before the intended `false` fallback result was returned.
- Each handler now catches cleanup failures and attaches them as suppressed to the original render exception. Temporal reconstruction independently attempts cleanup of its own resources and both child passes, so one child's teardown failure cannot prevent the other child from being closed.
- Fail-closed flags/status are still set before cleanup and are not reset by these runtime-failure paths.
- Commits: `0ed1721` (spatial), `a6a9e72` (temporal and child passes), `67a71c3` (camera motion), `9b91139` (optical flow).



## 39. Isolate temporal feature-toggle shutdown cleanup (2026-12-29)

- Source review found that `TemporalInputMonitor.tick()` closed temporal color history and temporal reconstruction sequentially when their config features were disabled.
- Both close paths intentionally aggregate and rethrow GL deletion failures after clearing their owned resource IDs. If color-history teardown threw, reconstruction teardown was skipped and the per-session transition flags were not updated; the render-frame event could also receive the cleanup exception.
- The transition now submits both independent close operations to `GlResourceCleanup`, reports the aggregated failure once after both attempts, and continues updating the feature-transition state. A failed GL deletion therefore cannot prevent the other temporal owner from closing or trigger repeated per-frame teardown attempts.
- This is exception-path hardening discovered by source inspection. It does not imply a reproduced driver failure or in-game verification.
- Commit: `804d686`. CI and runtime validation pending.


## 40. Rebind the live Minecraft target during interrupted-swap recovery (2026-12-29)

- Review of `WorldRenderScaler.recoverPendingMainTarget()` found that when Minecraft had already replaced its main `RenderTarget` object (for example during a resize/reload path), RenderCore discarded its stale recovery handle without explicitly binding the target Minecraft currently referenced.
- The recovery path now rejects a null main target and always calls `bindWrite(true)` on the current main target before clearing the saved recovery handle. This covers both the original output target and a replacement target, preventing a stale scaled-world FBO from remaining the active draw target after the main-target object has changed.
- This is defensive recovery hardening from source review; no runtime failure was reproduced. Validate with window resize / target recreation during and immediately after an interrupted world pass.
- Commit: `e9bfc4b`. CI pending.


## 41. Current project state refresh (2026-12-29)

### Primary development
- Active branch remains `rendercore-0.25.0-dev`; PR #1 remains open and unmerged.
- Code baseline `e482d0162ed8499adb30244c28c8492af2939744` passed GitHub Actions run #167.
- Documentation refresh moved the branch head to `ef3ca4fec5fb0861f44113345a7a6f9444cf5238`; CI run #170 was queued at the time of this update. Check live Actions before claiming that documentation commit's CI is complete.
- The current source already contains the safe shutdown guard: `WorldRenderScaler.close()` checks whether Minecraft still references `worldTarget` before calling `destroyBuffers()`. If the main-target reference cannot be restored, buffers are retained for context teardown. This is source-level evidence only; real client shutdown/reload remains untested.

### Parallel Dynamic Resolution
- Separate branch `agent/dynamic-resolution`, Draft PR #6 targeting `rendercore-0.25.0-dev`.
- Reviewed head `4c5d360677c3b724654a1d51eb2865c8bca42857`; CI #158 passed.
- The implementation is not integrated into the primary branch. Do not merge automatically or treat CI as runtime proof.

### Audit-only branch
- Clean audit branch `agent/audit-only`, Draft PR #8 targeting `rendercore-0.25.0-dev`.
- Exactly three Markdown reports: `COMPATIBILITY_AUDIT.md`, `OPENGL_STATE_AUDIT.md`, `RENDER_LIFECYCLE_AUDIT.md`. No Java/native code changes.
- PR #2 was closed unmerged because it mixed audit reports with a large source snapshot and implementation changes.
- The lifecycle report now distinguishes the old agent-branch bug from the current dev source, which already guards against destroying an installed main target.

### Scope clarifications
- The target HBM stack is NTM Decentralized Edition + its Space addon only. NTM Continuum, Continuum Space and Golem Core are out of scope.
- Colorwheel is installed and remains in the compatibility target.

### Runtime truth
- No current CI result proves actual Minecraft runtime behavior, shader correctness, GUI compatibility, GPU performance, or safe GL-context teardown.
- Keep OpenGL as the first runtime target; validate Iris + MakeUp and the user's actual modpack at a grouped checkpoint.
- Do not modify `main`, merge PR #1, PR #6 or PR #8, or port agent code without explicit user permission and appropriate review/runtime evidence.


## 37. Dynamic resolution + Iris integration pass (2026-12-29)

- Integrated the Dynamic Resolution controller/runtime, Sodium options, target-FPS/minimum-scale settings, English/Russian localization, and Java 21 smoke test on top of the Iris/DH attachment compatibility branch.
- Preserved the Iris readiness fail-closed gate and the OpenGL per-framebuffer read/draw buffer restoration fixes in `WorldRenderScaler`; the scaler now consumes `DynamicResolutionRuntime.effectiveScale()` at the world-pass boundary.
- The controller retains the configured render scale as its maximum and suspends/resets for disabled rendering, menus, unloaded worlds, unsupported paths and shutdown.
- Source-level integration only at this stage. CI and actual Minecraft 1.21.1 modpack runtime validation are still required; do not merge until both pass.


## 38. Dynamic-resolution eligibility guard (2026-12-29)

- The frame controller now suspends and resets to the configured base scale whenever the live scaler cannot consume a dynamic scale: Iris/DH attachment readiness is not verified, another scaler owns the target, or the scaler has failed closed after a render error.
- Eligibility is checked before frame-time samples are fed to the controller, preventing it from downscaling while RenderCore is actually rendering at native resolution.
- CI must be rerun after this guard change. Actual modpack runtime validation remains outstanding.

## 42. Dynamic Resolution + Iris integration follow-up (2026-12-29)

- Integration branch: `agent/dynamic-iris-integration`; Draft PR #13 targets `rendercore-0.25.0-dev`. Keep it unmerged pending runtime validation and explicit user approval.
- Source head validated by CI: `26edba9f3c7c7a84528308be5c5ae19ad8125efd`.
- Integrated PR #6's frame-time controller/runtime, persisted target-FPS/minimum-scale settings and Sodium controls with PR #12's Iris/DH depth-attachment and OpenGL FBO-state safeguards.
- Eligibility suspends dynamic scaling when the scaler is failed closed, another resolution scaler is loaded, Iris/DH depth attachments are unverified, vanilla Fabulous transparency owns a captured main-target chain, or Minecraft's main target is missing/zero-sized.
- A temporary controller reset to 100% does not clear `failedClosed`. Explicitly disabling RenderCore or selecting the native upscaler can clear it; disabling Dynamic Resolution while returning to native scale can also permit a retry.
- When temporal reconstruction forces `renderScale` from 100% to 75%, the configured Dynamic Resolution minimum is normalized again on load and through both temporal-mode setters.
- The frame-loop skips eligibility checks while RenderCore/Dynamic Resolution is off and short-circuits cheap blockers before querying Iris' reflective shader-pack API.
- Dependency-free smoke tests cover controller behavior, eligibility blockers and fail-closed reset semantics.
- CI runs #52452161603, #52452741842, #52452921365, #52453073636, #52453289977, #52453512776 and latest source run #52453754591 all passed; latest run completed Java 21 Gradle `build`, `DynamicResolutionControllerSmokeTest` and artifact upload. Artifact ID: `18116786792`.
- CI and source audits do not prove actual Minecraft runtime behavior. Test OpenGL first, then Iris + MakeUp, DH, Create/Flywheel, HBM/NTM, FancyMenu and JEI in the user's real instance.
- No changes were made to `main` or `rendercore-0.25.0-dev` by this integration branch. Do not merge PR #13 without explicit approval.


## 43. Iris API hot-path reflection cache (2026-12-29)

- Source review found that `IrisDepthAttachmentCompat.isShaderPackInUse()` performed `Class.forName`, `getMethod` and `IrisApi.getInstance()` on every eligibility query. The query can run on the render path, so repeated class/method resolution was unnecessary overhead.
- Cached the resolved Iris API instance and `isShaderPackInUse` method after first successful lookup. Subsequent checks invoke the cached method; failures remain fail-closed and are cached as unavailable.
- Commit: `3c09963c2ac3dbbb7a1470a625c68c7e91993592`.
- CI run #224 (`52544217463`) for this exact source commit completed successfully: Java 21 Gradle build and artifact upload both passed. Artifact ID `18152624232` (SHA-256 `136558fc77982a1389a16be744f485900222d11228851716c6dfd356310ec741`). The follow-up documentation head `a0c7a5c` also passed CI run #225 (`52544287373`), artifact ID `18152774218`.
- CI proves compilation/build and artifact packaging only; it does not prove runtime performance or compatibility.
- Iris 1.8.14 / Minecraft 1.21.1 has a separately documented depth-attachment issue with DH and replaced render targets; use the 1.21.1 NeoForge Window Resize Fix 1.3.1 as an external behavioral reference, not as proof that RenderCore's implementation is equivalent or runtime-correct.
- Runtime validation with the actual modpack remains outstanding. PR #13 remains Draft and unmerged.


## 44. Preserve Dynamic Resolution minimum-scale floor (2026-12-29)

- Source review found that minimum scale used nearest-step quantization. A manually configured floor such as 27% could round down to 25%, allowing Dynamic Resolution to render below the user's requested quality floor.
- Added a dedicated upward quantizer for the minimum bound. The base scale still uses nearest-step quantization; the minimum now rounds up to the next 5% step and remains clamped to the normalized base.
- Added smoke-test coverage for 26%, 27%, 99%, a minimum above the base, and a sustained-overload controller run proving the effective scale does not fall below the normalized minimum.
- Source commit: `da68c68d73e896e466e9cae92acee936802c83f4`; test commit: `5506110e1da500b140e0fef758213ddfdedab5d3`.
- Fresh CI for `5506110` is pending; the most recent completed run predates this source/test change. Do not treat this change as validated until a run for the current PR head completes.
- This is a config-bound correctness fix. It does not change rendering quality for the normal Sodium UI values (which already use 5% steps), and it does not establish runtime compatibility.


## 45. Dynamic Resolution minimum-floor CI validation (2026-12-29)

- The minimum-scale upward-quantization source/test batch completed CI successfully on Java 21.
- Workflow run #227 / ID `52545694696`, built code/test head `5506110e1da500b140e0fef758213ddfdedab5d3`: build job SUCCESS; Gradle build and artifact upload both completed successfully.
- Artifact `rendercore-0.25.0-dev`: ID `18154982647`, SHA-256 `ee48eaf6a50f98a67ffafad30d1f1410556353585f3140da55c1966bdca7d0ba`.
- Current PR branch head is documentation-only commit `388592e291ad63c3ab676f6917ac21ca31a262b1`, directly above the validated source/test head.
- PR #13 description records this validation. PR remains Draft/open and unmerged.
- CI validates build and dependency-free smoke tests only. Actual Minecraft 1.21.1 runtime validation with OpenGL, Iris + MakeUp, DH, Create/Flywheel, HBM/NTM, FancyMenu and JEI remains outstanding.


## 46. Iris 1.21.1 / DH source cross-check (2026-12-29)

- Re-read RenderCore's Iris target mixin, DH reconnect mixin, compatibility bridge, scaler world-pass lifecycle and smoke tests.
- Cross-checked the assumptions against the upstream Iris `1.21.1` source branch: `RenderTargets.resizeIfNeeded(int,int,int,int,DepthBufferFormat,PackDirectives)` uses private `currentDepthTexture` / `cachedDepthBufferVersion` and only reattaches owned framebuffers when the version changes; `DHCompatInternal.reconnectDHTextures(int)` has private `storedDepthTex` and skips reattachment when the texture ID is unchanged.
- The current RenderCore injection signatures and `storedDepthTex` shadow match those upstream declarations. The forced version transition and one-shot DH cache invalidation are consistent with the inspected upstream logic.
- Updated `RenderCore-0.24.0-dev/docs/IRIS_DEPTH_ATTACHMENT_ADAPTER.md` with direct upstream source links and the scope of this verification.
- No code bug was confirmed in this pass, so no speculative Java patch was made. CI cannot prove live Mixin application or GL behavior. Exact Iris 1.8.14 NeoForge + DH + MakeUp runtime testing remains required.
- Documentation commit: `b81bae25eede954ee4d29aecd6cf6bb896b3edfd`. PR #13 remains Draft/open/unmerged.
