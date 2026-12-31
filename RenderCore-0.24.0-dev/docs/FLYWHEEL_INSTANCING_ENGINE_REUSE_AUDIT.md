# Flywheel Instancing Engine Reuse and Iris Harness Injection Audit

## Status

Source/API architecture audit only. No production code, runtime behavior, configuration, or installed mods changed.

Target:
- Minecraft 1.21.1
- NeoForge 21.1.265
- Flywheel compile target 1.0.7-48
- Iris 1.8.14 beta.1
- Sodium 0.8.15
- OpenGL first

Upstream Flywheel source reference: `Engine-Room/Flywheel`, branch `1.21.1/dev`, inspected branch-head commit `b6181168d8669210eb22ab094b000dae244da704`. Its source metadata reports Flywheel 1.0.7; this is not byte-for-byte verification of the published 1.0.7-48 artifact.

## Executive decision

Do not write a second Flywheel Engine/DrawManager unless the stock instancing path proves unusable. Flywheel's existing `EngineImpl` + `InstancedDrawManager` already implement the complete visual lifecycle, instance management, light storage, normal rendering, crumbling, OIT, deletion, and fallback behavior.

A RenderCore-owned backend can potentially delegate to the stock instancing engine:

```java
new EngineImpl(level, new InstancedDrawManager(InstancingPrograms.get()), 256)
```

This is the same construction used by Flywheel's built-in `flywheel:instancing` backend. It is not yet safe to enable: RenderCore's Iris intermediate compilation harness is not wired into the live Flywheel pipeline creation path, and the current shader/material gates do not establish full OIT/crumbling coverage.

The best next implementation seam is the `Compile.ProgramStitcher.harness(marker, sources)` call inside `PipelineCompiler.create(...)`. A targeted redirect can supply the existing `IrisIntermediateCompilationHarness` without mutating Flywheel's private final `PipelineCompiler.harness` field. The marker distinguishes `instancing` from `indirect`, allowing the first Iris tier to adapt instancing only while leaving indirect untouched.

## 1. Stock Flywheel reload path

NeoForge's `FlwProgramsReloader.onResourceManagerReload(ResourceManager)` calls `FlwPrograms.reload(manager)`.

`FlwPrograms.reload`:
1. Clears the previous `InstancingPrograms` and `IndirectPrograms` instances.
2. Creates the new `ShaderSources`.
3. Builds the common vertex/fragment source component lists.
4. Calls `InstancingPrograms.reload(...)`.
5. Calls `IndirectPrograms.reload(...)`.

Both reload methods use `PipelineCompiler.create(...)`. Instancing returns early only when `GlCompat.SUPPORTS_INSTANCING` is false; otherwise it creates the instancing pipeline compiler and OIT programs, then publishes a new ref-counted `InstancingPrograms` instance.

The built-in backend's support predicate is:
- `GlCompat.SUPPORTS_INSTANCING`
- `InstancingPrograms.allLoaded()`
- no active shaderpack (`!ShadersModHelper.isShaderPackInUse()`)

Therefore shaderpack mode disables the stock backend through its support predicate, but does not by itself prove that the instancing programs were not loaded. A RenderCore backend must positively validate the adapted program path before advertising support.

## 2. Stock Engine is a complete visual lifecycle

Flywheel's built-in instancing Engine factory constructs:

```java
new EngineImpl(level, new InstancedDrawManager(InstancingPrograms.get()), 256)
```

The public source classes expose the following behavior:

### `EngineImpl`
- Creates a real `VisualizationContext` and `InstancerProvider`.
- Creates the frame plan by combining the DrawManager frame plan with light-storage updates.
- Tracks and updates render origin.
- Accepts light section and light update notifications.
- Runs regular rendering and crumbling rendering with GL-state restoration.
- Deletes DrawManager, light storage, and embedded-environment storage.
- Triggers Flywheel's fallback path on render exceptions.

### `InstancedDrawManager`
- Acquires the ref-counted `InstancingPrograms` instance.
- Creates mesh pool, VAO, instance texture buffer, instanced-light helper, and OIT framebuffer.
- Creates/initializes instancers and uploads instance buffers.
- Sorts and submits ordinary material draws.
- Runs the multi-pass OIT path for order-independent transparency.
- Handles crumbling instances and breaking textures.
- Deletes its GL resources and releases the program reference.

This is preferable to a custom no-op or partial Engine: it preserves Flywheel's existing Create visual lifecycle and instance semantics. The constructor allocates GL resources, so it must only be invoked after a positive support decision on a valid render-thread/context path. Runtime thread/context validation is still required.

## 3. Existing RenderCore Iris bridge is not yet connected

Reviewed RenderCore source on branch `agent/flywheel-indirect-iris-activation-seam-audit`:

- `FlywheelFlwProgramsMixin` injects only at the tail of `FlwPrograms.reload(ResourceManager)` to notify bridge lifecycle state.
- `FlywheelPipelineCompilerMixin` injects only at the tail of `PipelineCompiler.deleteAll()` to invalidate lifecycle state.
- `IrisIntermediateCompilationHarness<K>` extends Flywheel's `CompilationHarness<K>`, assembles Flywheel source through the original `KeyCompiler<K>`, and forwards completed stage sources to an Iris-owned program linker.
- `IrisIntermediateShaderInstanceFactory` provides the Iris shaderpack preprocessing and source composition.
- No current Mixin replaces the harness created by Flywheel's actual `PipelineCompiler.create(...)` path. The existing helper class is not a live replacement merely because it compiles and has smoke tests.

This is a critical distinction: a stock Engine delegating to `InstancingPrograms.get()` would still use the ordinary Flywheel GL program linker until the harness injection seam is connected.

## 4. Exact harness replacement seam

Flywheel's `PipelineCompiler.create(...)` builds a `Compile<PipelineProgramKey>.ProgramStitcher` through the shader builder chain and ends with:

```java
.harness(pipeline.compilerMarker(), sources)
```

`Compile.ProgramStitcher<K>` implements `CompilationHarness.KeyCompiler<K>`. Its public `harness(String marker, ShaderSources sources)` method simply returns:

```java
new CompilationHarness<>(marker, sources, this)
```

The existing RenderCore `IrisIntermediateCompilationHarness<K>` constructor already accepts:
- marker;
- `ShaderSources`;
- `CompilationHarness.KeyCompiler<K>`;
- a key-aware `Function<K, ShaderInstanceFactory>`.

This creates a clean injection option:

- Redirect the `ProgramStitcher.harness(marker, sources)` invocation inside `PipelineCompiler.create(...)`.
- Preserve the original `ProgramStitcher` as the `KeyCompiler`.
- For the `instancing` marker, return an `IrisIntermediateCompilationHarness` with a key-aware Iris factory provider.
- For the `indirect` marker, initially return the original Flywheel harness unchanged.
- Do not mutate or replace the private final `PipelineCompiler.harness` field after construction.

This shared factory is reached by both instancing and indirect program reloads. The marker is the explicit pipeline discriminator: `Pipelines.INSTANCING` uses `instancing`; `Pipelines.INDIRECT` uses `indirect`.

The exact Mixin descriptor, remapping behavior, and application gate must be verified against the target runtime JAR before implementation.

## 5. Key-aware Iris factory provider

Flywheel's `PipelineProgramKey` includes:
- `InstanceType<?> instanceType`;
- `ContextShader contextShader`;
- `LightShader light`;
- `MaterialShaders materialShaders`;
- `boolean useCutout`;
- `boolean debugEnabled`;
- `OitMode oit`.

The current RenderCore `FlywheelProgramRole` mapping distinguishes:
- `ContextShader.DEFAULT` → block role;
- `ContextShader.EMBEDDED` → embedded role;
- `ContextShader.CRUMBLING` → crumbling role.

The resolver must derive the role and shadow-pass state at the key-aware factory boundary, not capture a stale Iris pipeline/program at mod construction. Iris pipelines are replaceable; the existing `IrisProgramSourceResolver` already snapshots the pipeline generation and returns a resolved program object.

Remaining design checks:
- Confirm the exact mapping for shadow pass compilation and whether it is safe to query Iris shadow state during lazy program creation.
- Preserve the `PipelineProgramKey`'s material shader, light, cutout, debug, and OIT identity; never collapse distinct keys into one Iris program.
- Keep unknown material/role combinations rejected.
- Verify that Iris's derived program can preserve Flywheel's required sampler and uniform contracts.

## 6. First supported tier must not silently lose visuals

The stock `InstancedDrawManager` will invoke all of its paths:
- normal draws;
- OIT multi-pass draws for `Transparency.ORDER_INDEPENDENT`;
- crumbling draws using `ContextShader.CRUMBLING`.

A factory that returns an unavailable/no-op program for an unsupported material is not a valid backend: it could silently drop visuals while `supported()` remains true.

Therefore RenderCore must keep the backend unsupported until its capability decision covers every material/pass path the selected engine can execute, or provide an explicit, proven delegation/fallback mechanism. In particular:
- OIT must remain rejected until Iris framebuffer/output/blend contracts are handled.
- Crumbling must remain rejected until the damaged-block program, breaking texture sampler, and per-instance submission semantics are handled.
- Sable remains rejected until its lighting-scene and shader-template ABI is implemented.
- Shadow pass must remain rejected until the shadow program and pass-state contract is verified.
- MakeUp remains unverified until tested in the actual target stack.

The initial registration-only probe remains correct to keep `supported() == false`.

## 7. Existing harness lifecycle bug to fix before wiring

The current `IrisIntermediateCompilationHarness.delete()` sets `closed = true`, and later `get()` throws from `ensureOpen()`. That does not match Flywheel's `CompilationHarness` lifecycle.

Flywheel's `PipelineCompiler.deleteAll()` iterates the live compiler set and calls `PipelineCompiler.delete()`, which calls `harness.delete()`. This method is also invoked by `MaterialShaderIndices.Index.index(source)` when a newly encountered fog or cutout shader source is added. The same `PipelineCompiler` remains referenced by its `InstancingPrograms` / `IndirectPrograms` owner, and subsequent draws can call `get()` on that same harness after the cache clear. Flywheel's base `CompilationHarness.delete()` clears its shader cache/program map but does not permanently close the harness.

Therefore, before connecting the Iris harness:
- Make `IrisIntermediateCompilationHarness.delete()` preserve Flywheel's reusable clear semantics.
- Clear/delete cached Iris programs and intermediate shader objects, but do not permanently reject later `get()` calls.
- Keep a separate terminal-disposal path only if a real owner lifecycle is introduced and can prove the compiler will never be reused.
- Add a regression test: compile one key, call `delete()` through the Flywheel `PipelineCompiler.deleteAll()` path, then compile another key on the same harness successfully.

This is a concrete blocker for wiring the current helper into the live pipeline. It is not a problem in the stock Flywheel harness.

## 8. Recommended implementation sequence

1. Fix and test the custom harness's reusable delete/invalidation semantics.
2. Add a source-level Mixin redirect for the `ProgramStitcher.harness` call inside `PipelineCompiler.create`, gated to the `instancing` marker and the exact supported Flywheel/Iris versions.
3. Add fixture tests proving the redirect chooses the Iris harness only for instancing and leaves indirect on the original harness.
4. Add a key-to-role resolver test matrix for DEFAULT, EMBEDDED, CRUMBLING, shadow, OIT, cutout, and debug keys.
5. Verify that Flywheel's source reload creates the custom harness for instancing and that `PipelineCompiler.deleteAll()` clears it without making it unusable.
6. Wire a capability predicate that remains false until the full required material/pass coverage is proven.
7. Only then replace the registration probe's guarded factory with the stock `EngineImpl + InstancedDrawManager` factory.
8. Test Create visuals, moving blocks/entities, light updates, render-origin changes, crumbling, OIT, world unload, Iris pipeline replacement, MakeUp, and DH in the target modpack.

## Decision

A stock-engine delegation path is technically plausible and significantly safer than implementing Flywheel's visual lifecycle from scratch. The key missing piece is not an Engine implementation; it is a correct, key-aware Iris program harness injected into the live instancing compilation path, plus complete material/pass compatibility gates.

No production code changed. No local Gradle run or Minecraft dev launch performed by this audit. No JAR produced.
