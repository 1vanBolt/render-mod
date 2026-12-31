# Flywheel / NeoForge Backend Bootstrap and Coexistence Audit

## Status

Source-level audit plus follow-up implementation in stacked PR #83. PR #82 itself changes documentation only; PR #83 contains the opt-in code and optional dependency metadata.

Target:
- Minecraft 1.21.1
- NeoForge 21.1.265
- Flywheel 1.0.7-48 (compile-only target in RenderCore)
- Iris 1.8.14 beta.1
- Sodium 0.8.15
- OpenGL first; MakeUp remains unverified.

Upstream references:
- Flywheel 1.21.1/dev branch-head source snapshot `b6181168d8669210eb22ab094b000dae244da704` (2026-11-02; source metadata reports `flywheel_version=1.0.7`). This is not byte-for-byte provenance for the published `1.0.7-48` artifact; the exact runtime JAR has not been inspected.
- Colorwheel 1.21.1/dev source (backend priority and registration semantics).
- NeoForge mod metadata documentation (optional dependencies and load ordering).

## Executive decision

The safest registration point is the RenderCore mod constructor, after an optional NeoForge dependency edge orders RenderCore after Flywheel when Flywheel is installed. PR #83 implements an opt-in registration-only probe on top of this audit; it is not a functional renderer.

Do not register from `RenderCoreMixinPlugin.onLoad()`. That callback is intentionally early and currently performs the native renderer bootstrap before Minecraft initializes LWJGL. It is not the correct place to initialize Flywheel's API link or register a backend.

Do not put Flywheel API types in RenderCore's main entrypoint, provider catalog, or common integration interfaces. Keep every Flywheel-linked class behind a runtime presence check and an isolated client-only bootstrap class.

## 1. Existing RenderCore bootstrap facts

The RenderCore constructor initializes logging/config, builds the provider catalog, optionally invokes the Flywheel registration probe, then registers client event listeners. The probe is disabled by default and is reached only when Flywheel is present and `-Drendercore.flywheel.registrationProbe=true` is set.

The existing `ExternalModDiscovery.detect(...)` helper performs optional mod detection reflectively and catches reflective/linkage failures. It can identify Flywheel without introducing a hard class reference into the main entrypoint.

The existing `RenderCoreMixinPlugin.onLoad()` runs before client mixins and before Minecraft initializes LWJGL. Its current responsibility is native renderer bootstrap and mixin signature gating. It is not a suitable backend-registration callback.

Existing Flywheel bridge lifecycle code only tracks Flywheel program reloads, compiler invalidation, and Iris pipeline create/destroy events. It explicitly does not register a backend or compile shaders. Keep that separation.

## 2. Why mod ordering matters

Flywheel's public `Backend.REGISTRY` is initialized through:

```java
IdRegistry<Backend> REGISTRY = FlwApiLink.INSTANCE.createIdRegistry();
```

`FlwApiLink.INSTANCE` is loaded through Flywheel's `DependencyInjection.load(...)`, which reflectively calls `Class.forName("dev.engine_room.flywheel.impl.FlwApiLinkImpl")` and constructs the implementation.

Consequences:
- Merely initializing `Backend.REGISTRY` is not a passive API lookup; it loads Flywheel's implementation class.
- If Flywheel is absent, resolving this API fails with a linkage/classloading error.
- If RenderCore initializes the API before Flywheel's own mod constructor, it can create the API registry before Flywheel's backend initialization sequence has run. The registry object itself is shared, but this ordering should not be left implicit.

NeoForge supports an optional dependency with `ordering="AFTER"`. Its documented meaning is that RenderCore loads after Flywheel when Flywheel is present, without requiring Flywheel in packs that do not use Create/Flywheel.

Recommended metadata addition:

```toml
[[dependencies.rendercore]]
modId="flywheel"
type="optional"
versionRange="[1.0.7-48,1.0.8)"
ordering="AFTER"
side="CLIENT"
```

The version range is deliberately anchored at the exact ABI target rather than `[1.0.7,)`, because Maven qualifier ordering can make `1.0.7-48` compare below the unqualified `1.0.7` release. Validate this range against the actual mod-container version string in the target runtime before shipping.

This dependency is an ordering edge, not a required dependency. RenderCore must still load and work when Flywheel is absent.

## 3. Classloading boundary

Recommended call flow:

1. RenderCore's main constructor initializes its normal systems.
2. It calls optional-mod discovery for `flywheel`.
3. If Flywheel is absent, it logs `SKIPPED_FLYWHEEL_NOT_INSTALLED` and never resolves a Flywheel-linked class.
4. If Flywheel is present, it calls a dedicated `dev.rendercore.compat.flywheel.FlywheelBackendBootstrap` class.
5. That class checks the public API ABI/version and registry state, then registers exactly once.
6. It returns a structured outcome; failures disable only this optional integration and do not break the base OpenGL renderer.

Implementation constraints:
- No `Backend`, `Engine`, `SimpleBackend`, or Flywheel package type in `RenderCore` fields, method signatures, static initializers, or generic signatures.
- The Flywheel-specific bootstrap and Engine implementation live in their own package/class files and are referenced only after `ModList` reports Flywheel present.
- Do not use a static initializer to register the backend.
- Do not initialize GL capabilities or compile shaders during registration.
- Keep registration idempotent and distinguish `REGISTERED`, `ALREADY_REGISTERED`, `REGISTRY_FROZEN`, `API_MISMATCH`, and `FAILED`.
- A failed registration must not leave the integration marked as registered in RenderCore's own integration set.

The existing Mixin plugin should continue to inspect class resources with ASM rather than loading Mixin targets with `Class.forName`. Its backend-specific gate should eventually verify the required Flywheel API types/method descriptors, but that is separate from performing registration.

## 4. Registry timing

Flywheel's NeoForge `MinecraftMixin` calls `FlwImpl.freezeRegistries()` immediately before the initial `ReloadableResourceManager.createReload(...)` invocation inside the Minecraft constructor. `IdRegistryImpl.freezeAll()` freezes every Flywheel ID registry; any later `registerAndGet` throws `IllegalStateException`.

Therefore:
- Register from RenderCore's mod-construction path, not a reload listener, tick, world-load callback, or Mixin injection into Minecraft.
- The optional `AFTER` dependency ensures Flywheel's own constructor runs first when present.
- Both mod constructors run before the client Minecraft instance is constructed and reaches the registry-freeze point; verify this ordering in the actual NeoForge 21.1.265 dev launch before treating it as runtime-proven.
- Check `Backend.REGISTRY.isFrozen()` immediately before registration and report a controlled skip if it is already frozen.
- Do not attempt to unfreeze, reflectively mutate, or replace the registry.

## 5. Backend priority and Colorwheel coexistence

Flywheel 1.0.7-48 built-in priorities:
- `flywheel:indirect`: 1000 on non-Intel; 1 on Intel.
- `flywheel:instancing`: 500.
- `flywheel:off`: 0.

Colorwheel's inspected 1.21.1/dev source snapshot (tree commit `268455efe76666bb67300200d07a5ba02f680844`; not a byte-for-byte audit of the published 1.3.3 JAR) uses the same priority scheme:
- `colorwheel:indirect`: 1000 on non-Intel; 1 on Intel.
- `colorwheel:instancing`: 500.

Flywheel does not simply select the highest supported backend on every reload. It preserves a supported configured backend. If the configured backend is unsupported, it searches only entries after that backend in descending priority order. A backend above the configured choice is never considered as fallback. `defaultBackend()` itself sorts every registered backend by priority without filtering `isSupported()`; `chooseBackend()` then evaluates the configured backend and only lower-priority fallback candidates.

### Provisional RenderCore priority: 499

A RenderCore priority of 499 is the strongest initial candidate for a coexistence-first backend:
- It sits below the stock and Colorwheel instancing tier (500), so if a user explicitly selects one of those and it becomes unsupported, RenderCore is eligible as a lower-priority fallback.
- It sits above `flywheel:off` (0), so an explicit OFF selection remains OFF. This is desirable: RenderCore must not override the user's explicit decision to disable Flywheel rendering.
- On non-Intel, when indirect (1000) is preferred but unsupported, Flywheel can test instancing (500) and then RenderCore (499).
- On Intel, when instancing (500) is preferred but unsupported, RenderCore (499) can be considered.
- If Colorwheel's selected backend is supported, it remains selected; RenderCore must not displace it.

This is provisional, not a final constant. It must be validated against the exact Colorwheel release and every backend registered by the target modpack. Do not assign 500 or 1000: equal-priority tie order depends on registry insertion order and would make selection nondeterministic from RenderCore's perspective. Because the default choice is highest priority regardless of support, priority 499 is not the default while stock indirect (1000) or instancing (500) remains registered. If a user manually chooses the probe, fallback only searches lower priorities and may land on `flywheel:off`; never select the probe manually.

### User preference policy

- Supported user-selected backend: preserve it.
- Explicit `flywheel:off`: preserve it.
- Unsupported preferred backend: RenderCore may participate only through Flywheel's documented lower-priority fallback ordering.
- Colorwheel installed and supported: do not register a competing backend by default unless the user explicitly opts into RenderCore backend ownership.
- Colorwheel installed but unsupported: RenderCore can be a fallback candidate, but only after the actual backend selection and compatibility conditions are known.
- Never rewrite Flywheel's config or silently change the configured backend.

## 6. Capability predicate discipline

The `supported()` supplier is queried by Flywheel during backend selection on resource reload completion and level-renderer reload. Keep it cheap, side-effect-free, and safe to call more than once.

Allowed checks:
- Required Flywheel API types are present and ABI-compatible.
- Iris API is present and shaderpack state is known.
- Required RenderCore integration state is active.
- A supported shaderpack/material/pass contract has been positively identified.
- An external backend conflict policy permits RenderCore to participate.

Avoid:
- Shader compilation.
- Framebuffer or buffer allocation.
- Mutating GL state.
- Assuming an OpenGL context exists merely because the mod constructor has run.
- Loading `GlCompat` during backend registration. Flywheel's own indirect priority supplier explicitly defers reading `GlCompat.DRIVER` because loading it during backend registration can observe null GL capabilities.
- Treating unknown shaderpack support as true.

The first support predicate should fail closed. No active shaderpack contract means RenderCore is unsupported and Flywheel keeps/falls back to another backend.

## 7. First runtime milestone: registration-only probe

Do not instantiate an Engine or select the RenderCore backend in the first registration PR.

The current PR #83 probe attempts to verify:
- The backend registers before registry freeze, or returns `REGISTRY_FROZEN` without mutation.
- Flywheel exposes the unique ID in `Backend.REGISTRY`; a conflicting ID returns `ID_CONFLICT`.
- Priority 499 is observable and remains below the stock/Colorwheel instancing tier.
- `supported()` remains false, and the Engine factory throws if unexpectedly invoked.

The source-level probe does not yet prove the NeoForge runtime constructor order, registry visibility, reload behavior, or unchanged Create visuals. Those require the target dev launch.

### Why a no-op Engine is not a valid first milestone

Flywheel's `VisualizationManagerImpl.LateInit` calls `engine.createVisualizationContext()` and passes that context into visual recreation for block entities, entities, and effects. The public `VisualizationContext` contract must provide an `InstancerProvider`; Create and other mods' visuals can request instancers during recreation and later update them. Returning a dummy context, null provider, or no-op render methods would silently drop functional visuals or fail during visual recreation.

Therefore:
- Never report the backend as supported until it can accept and correctly render the visuals it is given.
- A diagnostic registration-only backend must stay unsupported and must not construct an Engine.
- The first selected backend milestone must implement a real `VisualizationContext`, `InstancerProvider`, instancer/instance lifecycle, frame plan, light semantics, normal rendering, crumbling, and deletion—or provide an explicit, safe delegation path to a proven backend.
- Do not use a “no-op Engine” to claim lifecycle readiness.

This is an important boundary: registration can be validated independently, but Engine lifecycle cannot be honestly smoke-tested by selecting a backend that does not yet implement Flywheel's visual contract.

## 8. Required validation matrix

| Scenario | Expected result |
|---|---|
| Flywheel absent | RenderCore starts normally; no Flywheel class is resolved |
| Flywheel present, Iris absent | registration may be diagnostic-only; Iris renderer remains unsupported |
| Flywheel + Iris, no shaderpack | custom shaderpack backend unsupported |
| Flywheel + Iris + supported pack contract | backend may become eligible after full capability gates |
| Flywheel + Iris + MakeUp | unsupported until exact MakeUp contract passes |
| Colorwheel present and supported | preserve Colorwheel selection |
| Colorwheel present but unsupported | RenderCore may be considered only as lower-priority fallback |
| User selects Flywheel OFF | keep OFF |
| User selects stock instancing and it is unsupported | RenderCore 499 may be considered |
| User selects stock indirect and it is unsupported | stock instancing is tested first, then RenderCore |
| Registry already frozen | controlled skip; no crash or reflective mutation |
| Backend reload/dimension change | old Engine deleted, new Engine lifecycle validated |

## Decision

Proceed with the isolated, opt-in registration-only probe in PR #83 and the optional `flywheel` dependency ordered `AFTER`. Do not treat the probe as a shippable renderer or claim runtime validation until the target NeoForge 21.1.265 launch verifies constructor order, classloading, registry state, and unchanged Create visuals.

Use priority 499 as a provisional coexistence value, not as a guaranteed final choice. Colorwheel's matching 500/1000 priorities make tie avoidance essential.

## Source references

### RenderCore (current proposal base)
- `RenderCore.java`: main mod constructor and provider initialization.
- `ExternalModDiscovery.java`: reflective optional-mod detection.
- `RenderCoreMixinPlugin.java`: early native bootstrap and class-resource signature gates.
- `FlywheelIrisBridgeLifecycle.java`: reload/invalidation telemetry only; no backend registration.

### Flywheel 1.0.7-48
- [Backend API](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/api/java/dev/engine_room/flywheel/api/backend/Backend.java)
- [BackendManagerImpl](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/main/java/dev/engine_room/flywheel/impl/BackendManagerImpl.java)
- [IdRegistryImpl](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/main/java/dev/engine_room/flywheel/impl/registry/IdRegistryImpl.java)
- [FlwApiLink](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/api/java/dev/engine_room/flywheel/api/internal/FlwApiLink.java)
- [DependencyInjection](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/api/java/dev/engine_room/flywheel/api/internal/DependencyInjection.java)
- [NeoForge Flywheel entrypoint](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/neoforge/src/main/java/dev/engine_room/flywheel/impl/FlywheelNeoForge.java)
- [Minecraft registry freeze hook](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/neoforge/src/main/java/dev/engine_room/flywheel/impl/mixin/MinecraftMixin.java)
- [Built-in backend priorities](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/backend/java/dev/engine_room/flywheel/backend/Backends.java)
- [Engine contract](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/api/java/dev/engine_room/flywheel/api/backend/Engine.java)
- [VisualizationContext contract](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/api/java/dev/engine_room/flywheel/api/visualization/VisualizationContext.java)
- [InstancerProvider contract](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/api/java/dev/engine_room/flywheel/api/instance/InstancerProvider.java)
- [VisualizationManagerImpl lifecycle](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/main/java/dev/engine_room/flywheel/impl/visualization/VisualizationManagerImpl.java)

### Colorwheel
- [ClrwlBackend source](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/common/src/main/java/dev/djefrey/colorwheel/ClrwlBackend.java)
- [Project and shaderpack compatibility notes](https://github.com/djefrey/Colorwheel)
- [NeoForge 1.21.1 release 1.3.3](https://www.curseforge.com/minecraft/mc-mods/colorwheel/files/10058304)

### NeoForge
- [NeoForge mod metadata and optional dependency ordering](https://docs.neoforged.net/docs/1.20.6/gettingstarted/modfiles/)


## 9. NeoForge construction ordering confirmation

The NeoForge/FancyModLoader construction path was inspected in `ModLoader.dispatchParallelTask(...)`. Mod construction work is dispatched through a parallel executor, but each mod's construction future is created with `CompletableFuture.allOf(depFutures)`, where `depFutures` are collected from the loader's resolved dependency graph. A mod's constructor task therefore waits for all dependency constructor tasks to complete.

This confirms why the optional `flywheel` dependency with `ordering="AFTER"` is meaningful even though mod constructors are otherwise dispatched in parallel: when Flywheel is present and the ordering edge is in the resolved graph, RenderCore's constructor is held until Flywheel's constructor has completed. Flywheel's constructor calls `FlwImpl.init()`, which initializes its built-in backends before RenderCore performs its registration.

This is source-level confirmation of the loader's dependency-future mechanism, not a launch test on NeoForge 21.1.265. The exact target runtime still needs a dev launch to verify the final resolved mod graph, nested/embedded mod metadata, and the actual version string. The relevant loader implementation can be reviewed in [FancyModLoader ModLoader.java](https://github.com/neoforged/FancyModLoader/blob/c78cf715c1c09d4d31eda385edf06da869eaf5c0/loader/src/main/java/net/neoforged/fml/ModLoader.java).

**Updated conclusion:** the proposed optional `AFTER` dependency is not merely conventional metadata; the loader's construction scheduler enforces it through dependency futures. This removes the previously noted uncertainty about constructor ordering at source level, while retaining the required target-runtime verification.
