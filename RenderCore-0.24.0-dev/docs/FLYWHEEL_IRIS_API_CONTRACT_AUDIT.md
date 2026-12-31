# Flywheel 1.0.7-48 / Iris 1.8.14 Backend API Contract Audit

## Status and scope

Source/API audit only. No runtime code, dependency, configuration, or installed-mod changes.

Reviewed upstream source snapshots:
- Flywheel: `Engine-Room/Flywheel`, branch `1.21.1/dev`, commit `dbc2c6318e7626298948e6d75734350a2cd99044` (the 2026-09-20 version-bump commit associated with the 1.0.7-48 publication).
- Iris: `IrisShaders/Iris`, commit `eb7afb99f747cc8ed5ee4072119539035d33cefd` (build declares Iris 1.8.14 and Minecraft 1.21.1).

This is a source-level API audit, not byte-for-byte inspection of the published JARs. The Iris source snapshot's build currently declares NeoForge 21.1.229 and Sodium 0.8.12-beta.1; the user's runtime target is NeoForge 21.1.265 and Sodium 0.8.15. Those differences do not invalidate the inspected public API signatures, but do require runtime verification.

## Executive findings

1. **A public Flywheel backend registration seam exists.** Implement `Backend`, create it through `SimpleBackend.builder()`, and register with `Backend.REGISTRY`. No private registry mutation is needed.
2. **Registration is early and one-shot.** Flywheel freezes all `IdRegistry` instances at the start of Minecraft's initial resource reload. Registering after that point throws `IllegalStateException`. A RenderCore registration must occur during mod construction / before the Minecraft instance begins its initial resource reload; do not defer it to a resource-reload listener.
3. **Backend selection is priority-sensitive and not a general retry loop.** Flywheel preserves a supported configured backend. If it is unsupported, it searches only entries *after* that backend in descending priority order. A backend above the configured choice is not considered as fallback. Priority therefore needs explicit policy and coexistence testing.
4. **Engine is a substantial lifecycle contract, not a marker.** The Engine owns visualization context, frame plan, render origin, light-section updates, regular render, crumbling render, and render-thread resource deletion.
5. **Iris public API does not expose the active pipeline/program objects.** Iris 1.8.14 API v0 exposes shaderpack-in-use and shadow-pass state, but no public `WorldRenderingPipeline`, shader program map, program role, framebuffer, or reload generation. A generic shaderpack adapter cannot be built from the public Iris API alone; it needs a carefully guarded internal integration seam or an opt-in pack contract.
6. **Iris pipeline objects are dimension-scoped and replaceable.** `PipelineManager` keeps pipelines per dimension and destroys/recreates them during reload. Any integration that captures pipeline/program objects must invalidate them on reload and dimension changes.

## Flywheel 1.0.7-48: public registration contract

### Backend and SimpleBackend

`dev.engine_room.flywheel.api.backend.Backend` exposes:
- `Backend.REGISTRY`;
- `Engine createEngine(LevelAccessor level)`;
- `int priority()`;
- `boolean isSupported()`.

`dev.engine_room.flywheel.lib.backend.SimpleBackend.Builder` exposes:
- `engineFactory(Function<LevelAccessor, Engine>)`;
- `priority(int | IntSupplier)`;
- `supported(BooleanSupplier)`;
- `register(ResourceLocation)`.

The builder requires both an engine factory and support predicate. Registration calls `Backend.REGISTRY.registerAndGet`; duplicate IDs are rejected by the registry. Use a unique ID such as `rendercore:iris_instancing`. Do not register through reflection or replace an existing ID.

### Registry freeze and classloading

On NeoForge, `FlywheelNeoForge` registers listeners and calls `FlwImpl.init()` from its mod constructor. `FlwImpl.init()` initializes Flywheel's backend config and built-in backend registrations.

Flywheel's NeoForge `MinecraftMixin` injects into the Minecraft constructor immediately before the initial `ReloadableResourceManager.createReload(...)` call and invokes `FlwImpl.freezeRegistries()`. `IdRegistryImpl.freezeAll()` then freezes every registry; subsequent registration throws.

Consequences:
- Register from RenderCore's mod-construction path, after the Flywheel API link is available, and before Minecraft construction reaches initial resource reload.
- Do not use `RegisterClientReloadListenersEvent`, `EndClientResourceReloadEvent`, or a later client tick as the registration point.
- Guard optional Flywheel presence before resolving Flywheel-only classes. The registration class itself should be isolated behind a classloading-safe compatibility entry point.
- Add a preflight diagnostic for `Backend.REGISTRY.isFrozen()`; if registration is already too late, fail closed and report the reason rather than crashing startup.

The exact ordering between RenderCore and Flywheel mod constructors must be verified in the NeoForge target environment. A hard mod dependency/order constraint may be needed if the API link is not guaranteed to be initialized before RenderCore's constructor.

### Selection semantics and priority trap

Flywheel's `BackendManagerImpl.chooseBackend()` behaves as follows:
1. Read the configured preferred backend.
2. If it is supported, select it immediately.
3. Otherwise sort all registered backends by descending priority.
4. Find the preferred backend's index and test only entries after it.
5. If none are supported, select the off backend.

This is not equivalent to “choose the highest-priority supported backend” in all cases. For example, if the user explicitly configures stock `instancing` (priority 500), a RenderCore backend with priority 750 is *before* that configured backend and will not be considered as its fallback. If the configured backend is stock `indirect` (priority 1000), a RenderCore backend at 750 can be considered.

Design requirements:
- Do not choose a priority based only on the built-in values. Inspect the user's configured preference and third-party backends.
- Preserve a supported user-selected backend; never override it merely because RenderCore is present.
- Test default selection, explicit stock indirect, explicit stock instancing, Colorwheel present, and unsupported preferred backend.
- If Flywheel's public API does not expose the configured preference or selection decision sufficiently for safe coexistence, prefer conservative rejection over forcing activation.
- Avoid claiming that registration guarantees activation. Backend selection is performed on resource reload completion and level-renderer reload, not at registration time.

### Engine lifecycle

The exact `Engine` interface requires:
- `createVisualizationContext()`;
- `createFramePlan()`;
- `renderOrigin()` and `updateRenderOrigin(Camera)`;
- `lightSections(LongSet)`;
- `onLightUpdate(SectionPos, LightLayer)`;
- `render(RenderContext)`;
- `renderCrumbling(RenderContext, List<CrumblingBlock>)`;
- `delete()`.

The interface documents that `render`, `renderCrumbling`, and `delete` execute on the render thread. The frame plan is executed before `render`; crumbling rendering follows normal rendering.

Flywheel's `VisualizationManagerImpl.LateInit` constructs the Engine lazily, then creates the VisualizationContext and composes visual recreation/update plans with `engine.createFramePlan()`. `delete()` is called when the level's visualization manager is invalidated. Therefore:
- Avoid GL allocation in `isSupported()` or backend registration.
- Construct the Engine without unsafe GL work if its creation can happen before the render thread; defer GL-dependent initialization to a known render-thread lifecycle boundary.
- Ensure all GPU resources are released in `delete()`.
- A no-op Engine still needs valid visualization and frame-plan behavior; a “registered no-op backend” is not automatically a safe no-op implementation.
- First milestone may intentionally render no custom visuals, but must preserve a valid fallback path and must not suppress Flywheel visuals accidentally.

### Built-in backend predicates

At the pinned Flywheel source snapshot:
- stock instancing requires `GlCompat.SUPPORTS_INSTANCING`, loaded instancing programs, and `!ShadersModHelper.isShaderPackInUse()`;
- stock indirect requires `GlCompat.SUPPORTS_INDIRECT`, loaded indirect programs, and `!ShadersModHelper.isShaderPackInUse()`.

This confirms the earlier source-level finding that the stock GPU backends reject shaderpack mode. It does not prove which backend is selected in a particular running instance.

## Iris 1.8.14: public vs internal boundary

### Public API v0

`IrisApi.getInstance()` exposes:
- `getMinorApiRevision()` (revision 2 in this source);
- `isShaderPackInUse()`;
- `isRenderingShadowPass()`;
- UI/config helpers;
- `getSunPathRotation()`.

It does **not** expose:
- active `WorldRenderingPipeline` or `IrisRenderingPipeline`;
- program maps, program keys, shader roles, or compiled program handles;
- framebuffer/render-target ownership or attachment routing;
- resource/shaderpack reload generation;
- a callback for Flywheel backend pass submission.

Therefore Iris API v0 is suitable for a coarse support predicate and shadow-pass rejection, but insufficient for actual program adaptation or state ownership.

### Internal pipeline access

In the pinned source:
- `Iris.getPipelineManager()` provides access to `PipelineManager`;
- `PipelineManager.getPipelineNullable()` returns the current `WorldRenderingPipeline`;
- `PipelineManager.preparePipeline(dimension)` selects/creates a per-dimension pipeline;
- `PipelineManager.destroyPipeline()` destroys all cached pipelines, clears them, and increments a Sodium shader reload version counter;
- `WorldRenderingPipeline` exposes pass/phase and rendering lifecycle methods, but not a general public API for Flywheel program lookup.

These are Iris implementation details, not the public mod API. Any use requires a dedicated compatibility layer, exact-version guards, and reload invalidation. Do not scatter direct references to Iris implementation classes through common RenderCore code.

The pipeline is dimension-scoped and replaceable. Do not cache a pipeline, shader map, or program handle across shaderpack reload or dimension pipeline replacement. Use identity/generation tracking at the integration boundary and rebuild dependent resources after a successful reload.

## Recommended implementation shape

### Registration module

- A client-only, optional Flywheel compatibility entry point.
- Registration in the earliest safe mod lifecycle callback before initial resource reload.
- A classloading guard that does not resolve Iris implementation classes unless Iris is present.
- A unique RenderCore backend ID.
- A support predicate limited to cheap, side-effect-free checks: required mods/API classes present, GL context/capabilities already initialized, Iris shaderpack active, and no known external backend ownership conflict.
- No shader compilation, GL allocation, pipeline capture, or framebuffer mutation inside `isSupported()`.

### Engine and DrawManager

- Implement the full Flywheel Engine contract explicitly.
- Keep Engine lifecycle separate from the instanced DrawManager.
- Defer GL resource creation until the correct render-thread stage.
- Use `delete()` as the single authoritative disposal boundary.
- Treat crumbling as a separate unsupported capability in the first tier; reject or safely delegate rather than silently dropping the callback.
- Do not return an empty/no-op frame plan if instance update ordering or visualization recreation requires work. Build a minimal Engine fixture that exercises create, frame-plan, render, crumbling, light update, and delete.

### Iris adapter

- Public Iris API may gate “shaderpack active” and “shadow pass active”.
- Internal pipeline/program inspection must live in one Iris-version-specific adapter module.
- Detect pipeline identity changes and resource reload completion; invalidate all dependent program bindings.
- Keep shaderpack program-role/material eligibility fail-closed.
- No assumption that MakeUp exposes a stable generic program contract.

## Required tests before a backend skeleton is accepted

1. **Registration timing:** register before initial reload; assert registry not frozen; verify late registration fails predictably in an isolated test.
2. **Classloading:** run without Flywheel, without Iris, with Flywheel only, Iris present/no pack, Iris with active pack.
3. **Selection matrix:** default preference; explicit `indirect`; explicit `instancing`; unsupported preferred backend; external backend registered.
4. **Lifecycle:** lazy Engine construction, frame plan completion before render, render-thread deletion, repeated world reload/dimension change.
5. **Iris reload:** shaderpack toggle, failed shaderpack compile/fallback, successful reload, dimension pipeline replacement.
6. **State safety:** framebuffer/program/sampler/blend/depth restoration after both successful and rejected draws.
7. **Fallback:** no custom activation when any capability is unknown; Flywheel's fallback backend remains usable.

## Decision

The minimal backend skeleton is technically feasible through Flywheel's public `Backend` / `SimpleBackend` API, but the timing and priority semantics are stricter than the architecture proposal currently states. Iris's public API alone is not enough for the shaderpack-aware renderer; the implementation will need a narrow, version-pinned internal Iris adapter.

Do not begin real DrawManager submission until registration timing, selection policy, Engine lifecycle, and Iris pipeline invalidation are represented by tests.

## Source references

### Flywheel (pinned commit `dbc2c6318e7626298948e6d75734350a2cd99044`)
- [Backend.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [Engine.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [SimpleBackend.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/java/dev/engine_room/flywheel/lib/backend/SimpleBackend.java)
- [BackendManagerImpl.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [IdRegistryImpl.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)
- [VisualizationManagerImpl.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)
- [Backends.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [FlywheelNeoForge.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [MinecraftMixin.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/MinecraftMixin.java)

### Iris (pinned commit `eb7afb99f747cc8ed5ee4072119539035d33cefd`)
- [IrisApi.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/api/java/net/irisshaders/iris/api/v0/IrisApi.java)
- [IrisApiV0Impl.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/apiimpl/IrisApiV0Impl.java)
- [PipelineManager.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/PipelineManager.java)
- [WorldRenderingPipeline.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/WorldRenderingPipeline.java)
- [IrisRenderingPipeline.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java)
- [Iris build version](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/build.gradle.kts)
