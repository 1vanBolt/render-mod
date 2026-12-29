# RenderCore 0.25.0-dev — Development Handoff

## Current baseline

- Repository: `1vanBolt/render-mod`
- Active development branch: `rendercore-0.25.0-dev`
- Current baseline commit: `e482d0162ed8499adb30244c28c8492af2939744`
- Primary PR: [#1 — RenderCore 0.25.0-dev](https://github.com/1vanBolt/render-mod/pull/1), open, not merged.
- Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21.
- Windows 10 22H2 / Prism Launcher.
- User hardware: Intel Core i7-9750H, 32 GB RAM, NVIDIA GTX 1650 4 GB + Intel UHD 630.
- Current verified CI for baseline commit: RenderCore build run #167 succeeded.

Do not modify `main`, do not merge PRs, and do not claim Minecraft runtime validation unless the user has actually run the build in their instance.

## User's compatibility and product requirements

- Preserve functional mods; do not solve performance by recommending their removal.
- Treat FancyMenu and JEI GUI screens, overlays, focus, search widgets and input behavior as first-class compatibility requirements.
- Target the user's actual stack: Sodium 0.8.15, Iris 1.8.14 beta, MakeUp shaders, Distant Horizons 3.4.1, Create 6.0.10 with Aeronautics/add-ons, HBM/NTM Decentralized Edition and its Space addon, Sable, Veil, Colorwheel, and related client mods.
- HBM/NTM transparent doors and Sable moving/sub-level visuals (wheels/cart) are known compatibility concerns. Treat the Sable moving-object issue as a separate render-path problem, not automatically as texture alpha.
- Do not expand scope to NTM Continuum, Continuum Space or Golem Core.
- OpenGL is the primary target for current development. Iris/MakeUp compatibility follows.
- User prefers large, coherent implementation batches rather than tiny repetitive patches.

## Architecture truth

- Current live Minecraft rendering still uses the normal OpenGL context, window, input and presentation path.
- RenderCore currently provides in-process world render scaling/compositing and existing spatial/temporal experiments.
- APIRender and GGTU are not merged into RenderCore. Provider descriptors are not proof of backend integration.
- Native DX12/Vulkan execution, JNI renderer replacement, native swapchain presentation and real GPU execution are not currently validated. Native backend configuration remains opt-in/disabled by default.
- No APIRender native DLLs are bundled. Do not reverse engineer vendor DLLs or bypass third-party license boundaries.

## 0.25.0-dev implementation status

- World scaling is scoped to the world-render method; GUI/HUD composition remains at native resolution.
- The world target is restored/composited to Minecraft's native target after the world pass.
- Exceptional world-render exits have a dedicated abort/recovery path.
- GL state restoration is centralized through guarded restore helpers in sensitive compositor paths.
- Temporal history, camera motion-vector and experimental optical-flow paths have separate diagnostics and fail-closed behavior.
- GPU pass timing, frame ledger and optional diagnostics are present; diagnostic overlays are not forced on by default.
- Renderer shutdown closes diagnostic/temporal resources and renderer-owned GPU resources.
- `WorldRenderScaler.close()` checks whether Minecraft still references `worldTarget` before calling `destroyBuffers()`. If the target remains the main target after a failed restoration, buffers are retained for context teardown instead of being explicitly destroyed while still referenced.
- The current source-level lifecycle guard has not been validated in a running Minecraft shutdown/reload cycle.

## Parallel work — Dynamic Resolution

- Separate branch: `agent/dynamic-resolution`
- Draft PR: [#6 — Agent / Parallel Development](https://github.com/1vanBolt/render-mod/pull/6)
- Reviewed head at handoff: `4c5d360677c3b724654a1d51eb2865c8bca42857`
- CI #158 succeeded, including Gradle build, tests and smoke tasks.
- Implements a frame-time-driven dynamic render-scale controller with EMA/rolling signal, warmup, hysteresis, cooldown, quantized scale steps, user base-scale preservation and capability-aware activation.
- It is **not integrated into the primary development branch**. Keep it separate until deliberately reviewed and tested. Do not merge automatically.

## Audit-only work

- Audit branch: `agent/audit-only`
- Draft PR: [#8 — Agent / Audit & Check-Up](https://github.com/1vanBolt/render-mod/pull/8)
- Markdown-only: `COMPATIBILITY_AUDIT.md`, `OPENGL_STATE_AUDIT.md`, `RENDER_LIFECYCLE_AUDIT.md`.
- No Java/native code changes belong in this branch.
- The lifecycle report records a high-severity hazard found in the agent's original implementation and notes that the current dev branch already has a source-level guard for it.
- PR #2 was closed unmerged because it mixed audit reports with a large source snapshot and implementation changes.

## Build and CI

Run on Windows with JDK 21 from the project directory:

```powershell
.\gradlew.bat build --console=plain
```

The Gradle `check` lifecycle includes dependency-free smoke tests for frame generation, frame ledger, overlay layout, temporal frame tracking, frame-generation capability, temporal matrix utilities, logging sessions, provider catalog, native backend selection and GL state restoration.

GitHub Actions build for baseline commit `e482d0162ed8499adb30244c28c8492af2939744` succeeded (run #167). CI proves compilation and configured tests only; it does not prove modpack compatibility, correct GPU output, shader behavior, or safe renderer shutdown.

## Runtime verification still required

1. Launch the user's real NeoForge instance with OpenGL and no shader pack first.
2. Verify world entry/exit, repeated world reload, window resize and client shutdown.
3. Verify Iris + MakeUp, then Distant Horizons, Create/Flywheel/Aeronautics, HBM/NTM, Sable, Veil and Colorwheel.
4. Verify FancyMenu and JEI screens, focus, search widgets, overlays and input.
5. Inspect `rendercore.log` and frame-time behavior during scene changes and Create rail/contraption activity.
6. Only after a stable OpenGL baseline, evaluate alternate/native backends.

Never describe CI success as a successful Minecraft runtime test.

## Dynamic Resolution + Iris integration follow-up

- Integration branch: `agent/dynamic-iris-integration`, Draft PR #13.
- The integration must carry both `dev.rendercore.performance.DynamicResolutionController` and `DynamicResolutionRuntime`; the scaler and client event loop depend on them.
- Keep `DynamicResolutionControllerSmokeTest` under `src/test/java` and register `dynamicResolutionSmokeTest` in Gradle `check`. A successful compile alone is not enough to validate the controller.
- The frame-loop eligibility guard suspends dynamic scaling when the world scaler is failed closed, another scaler owns the target, or Iris/DH depth attachment readiness is not established.
- CI and source checks do not replace runtime validation in the user's Minecraft 1.21.1 OpenGL modpack. Do not mark Iris/MakeUp, DH, Create, HBM/NTM or GUI compatibility as runtime-verified until tested in-game.
- `RenderCoreConfig` persists `dynamicResolutionTargetFps` and `dynamicResolutionMinScale`; render-scale changes must re-normalize the minimum scale against the configured base.
- Sodium's RenderCore page exposes the Dynamic Resolution toggle, target FPS and minimum-scale controls; keep all three bound to the persisted config settings.
- Dynamic Resolution eligibility also excludes the vanilla Fabulous transparency PostChain path: RenderCore intentionally renders that path at native resolution because its passes retain captured main-target references. Keep the controller suspended there, and cover every eligibility blocker in the smoke test.
- When temporal reconstruction forces the base render scale from 100% to 75%, normalize the Dynamic Resolution minimum again. Apply the same bound normalization on config load and when either temporal-mode setter changes the base scale, so Sodium never displays a minimum above the actual base.
- A Dynamic Resolution fail-closed reset to 100% is not an explicit user request to retry the scaler. Preserve `failedClosed` while Dynamic Resolution remains enabled; clear it only when RenderCore is explicitly disabled or Dynamic Resolution is disabled while selecting a native path. The smoke test covers this distinction.
- Eligibility also requires a live, non-zero-sized Minecraft main render target. During target teardown/minimization or an unavailable output surface, the controller must stop sampling rather than react to frame intervals that cannot be affected by world scaling.
- Fail-closed recovery distinguishes an explicit native-upscaler selection from a temporary 100% controller reset. Selecting the native upscaler or disabling RenderCore clears the failure; merely returning to 100% while Dynamic Resolution remains enabled does not.
- Keep the per-frame eligibility check cheap when Dynamic Resolution is unused: skip it entirely unless RenderCore and Dynamic Resolution are enabled, and short-circuit failed-closed/conflicting-scaler/invalid-target/transparency cases before querying Iris' reflective shader-pack API.
