# Iris 1.21.1 Compatibility Audit

Status: source-level audit only. No Iris adapter is implemented and no Minecraft runtime compatibility is claimed.

## Scope

Reviewed the Iris `1.21.1` source branch, targeting the NeoForge 1.21.1 family used by RenderCore:

- `common/src/api/java/net/irisshaders/iris/api/v0/IrisApi.java`
- `common/src/main/java/net/irisshaders/iris/mixin/MixinLevelRenderer.java`
- `common/src/main/java/net/irisshaders/iris/mixin/MixinGameRenderer.java`
- `common/src/main/java/net/irisshaders/iris/mixin/MixinRenderTarget.java`
- `common/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java`
- `common/src/main/java/net/irisshaders/iris/pipeline/FinalPassRenderer.java`
- `common/src/main/java/net/irisshaders/iris/targets/RenderTargets.java`

## Findings

### 1. The public Iris API is not a render lifecycle API

The public `IrisApi` exposes shader-pack state, shadow-pass state, configuration and UI helpers. It does not expose callbacks for the beginning/end of world rendering or a supported way to rebind Iris' internal depth attachments.

The `WorldRenderingPipeline` interface has lifecycle methods such as `beginLevelRendering()` and `finalizeLevelRendering()`, but it lives in Iris' implementation package and is not the public addon API. Depending on it directly would tie RenderCore to Iris internals and version-specific mixin targets.

### 2. Iris lifecycle is nested inside the RenderCore world pass

Iris' `MixinLevelRenderer` calls `pipeline.beginLevelRendering()` after the vanilla main framebuffer clear, and calls `pipeline.finalizeLevelRendering()` immediately before `LevelRenderer.renderLevel` returns. Its `MixinGameRenderer` calls `finalizeGameRendering()` at the tail of `GameRenderer.renderLevel`.

Consequently, a RenderCore wrapper around `GameRenderer.renderLevel` encloses these Iris operations. RenderCore's `WORLD_PASS_BEGIN` occurs before the wrapped method, while `BEFORE_COMPOSITE` occurs after the Iris final pass. This is a useful outer lifecycle boundary, but it is too late to repair Iris' internal attachments before Iris starts rendering.

### 3. Depth attachment identity can be missed when RenderCore swaps the main target

This is the primary source-level compatibility risk.

- When an Iris pipeline is created, `IrisRenderingPipeline` captures the current Minecraft main target's depth texture ID and depth-buffer version, then constructs `RenderTargets` with those values.
- At each `beginLevelRendering()`, Iris reads the *current* main target and calls `RenderTargets.resizeIfNeeded(version, depthTextureId, width, height, ...)`.
- `MixinRenderTarget` increments Iris' depth-buffer version when `destroyBuffers()` is called. The version is stored per RenderTarget object; it does not encode the identity of the RenderTarget itself.
- `RenderTargets.resizeIfNeeded()` updates `currentDepthTexture` and reattaches owned framebuffer depth attachments only when the supplied version differs from its cached version. A different depth texture ID by itself does not trigger that path.

RenderCore creates a separate `MainTarget` for the scaled world pass and temporarily exposes it as Minecraft's main target. A newly created target can have the same initial depth-buffer version as the original main target. If Iris captured the original target during pipeline creation, the first scaled frame can therefore present a different depth texture ID with an equal version. Iris' current change test can miss that target switch and retain attachments referencing the original depth texture.

This is a concrete structural mismatch in the inspected source. The exact visual/runtime symptoms still require an in-game test; do not describe them as confirmed without one.

### 4. Iris' final pass follows the currently installed main target

`FinalPassRenderer.renderFinalPass()` obtains `Minecraft.getInstance().getMainRenderTarget()` during the final pass and writes its final output to that target. It also reads its current dimensions there. This is compatible with the idea of an outer RenderCore target swap, provided Iris' depth and auxiliary attachments are synchronized first.

### 5. Iris notices scaled dimensions, but that does not solve target identity

`IrisRenderingPipeline.beginLevelRendering()` calls `RenderTargets.resizeIfNeeded()` with the current main target's dimensions. A changed render scale can therefore trigger Iris' size-dependent reallocations. However, the depth reattachment decision is separately keyed to the per-target version, so a size change alone does not guarantee that the current depth texture is attached.

## Recommended integration strategy

1. Keep the generic RenderCore Hook SPI as the outer lifecycle contract; do not pretend it alone provides Iris compatibility.
2. Build an optional, version-gated Iris adapter/mixin that runs before Iris begins its world rendering and ensures Iris' cached depth texture and framebuffer attachments refer to the currently installed RenderCore world target.
3. Prefer an upstream Iris fix or supported Iris extension that treats a changed depth texture ID as a depth attachment change, in addition to checking the version counter.
4. Avoid calling Iris' internal pipeline methods manually, replacing its pipeline, or taking ownership of Iris' framebuffer objects.
5. On unsupported Iris versions or if the adapter cannot establish the expected target state, keep RenderCore scaling disabled for that frame/session and preserve native rendering.
6. Runtime-test shader-pack enabled/disabled transitions, target resize, render-scale changes, dimension changes, shader reload, Fabulous transparency, hand rendering, and shutdown.

## Source references

All references below point to the Iris `1.21.1` branch:

- [IrisApi.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/api/java/net/irisshaders/iris/api/v0/IrisApi.java)
- [WorldRenderingPipeline.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline/WorldRenderingPipeline.java)
- [MixinLevelRenderer.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/mixin/MixinLevelRenderer.java)
- [MixinGameRenderer.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/mixin/MixinGameRenderer.java)
- [MixinRenderTarget.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/mixin/MixinRenderTarget.java)
- [IrisRenderingPipeline.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java)
- [FinalPassRenderer.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline/FinalPassRenderer.java)
- [RenderTargets.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/targets/RenderTargets.java)

## Explicit limitations

- This audit does not modify Iris or RenderCore production code.
- It does not establish compatibility with every Iris 1.21.1 build or shader pack.
- It does not validate interaction with Distant Horizons, Create/Flywheel, Veil, HBM/NTM, or other mods.
- No PR merge or runtime claim is implied by this report.
