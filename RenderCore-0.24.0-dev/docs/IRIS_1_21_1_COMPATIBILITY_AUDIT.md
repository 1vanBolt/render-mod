# Iris 1.21.1 Compatibility Audit

Status: source-level audit only. No Iris adapter is implemented and no Minecraft runtime compatibility is claimed.

## Scope

Reviewed the Iris `1.21.1` source branch, targeting the NeoForge 1.21.1 family used by RenderCore:

- `common/src/api/java/net/irisshaders/iris/api/v0/IrisApi.java`
- `common/src/main/java/net/irisshaders/iris/mixin/MixinLevelRenderer.java`
- `common/src/main/java/net/irisshaders/iris/mixin/MixinGameRenderer.java`
- `common/src/main/java/net/irisshaders/iris/mixin/MixinRenderTarget.java`
- `common/src/main/java/net/irisshaders/iris/pipeline/PipelineManager.java`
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

- `MixinLevelRenderer.iris$setupPipeline` calls `PipelineManager.preparePipeline()` at `LevelRenderer.renderLevel` HEAD.
- `PipelineManager` caches pipelines per dimension. A pipeline created while RenderCore scaling is inactive can therefore remain cached after scaling is enabled.
- RenderCore swaps Minecraft's main target before the wrapped world-render invocation. A pipeline first created during an active scaled pass sees the scaled target; the problematic transition is a cached pipeline created earlier against the native target, followed by a switch to the scaled target (and vice versa).
- `IrisRenderingPipeline.beginLevelRendering()` reads the current main target's depth texture ID and depth-buffer version, then calls `RenderTargets.resizeIfNeeded(version, depthTextureId, width, height, ...)`.
- `MixinRenderTarget` increments Iris' depth-buffer version when `destroyBuffers()` is called. The version is stored per `RenderTarget` object; it does not encode the identity of the `RenderTarget` itself.
- `RenderTargets.resizeIfNeeded()` compares the supplied version with `cachedDepthBufferVersion`. It updates `currentDepthTexture` and reattaches Iris-owned framebuffer depth attachments only when those versions differ. A changed depth texture ID alone does not trigger reattachment.
- The method returns `sizeChanged`, not `recreateDepth`. A depth-only attachment refresh can therefore happen without the pipeline's size-recalculation branch; that is expected because the attachment refresh itself is performed inside `RenderTargets`.

RenderCore creates a separate `MainTarget` for the scaled world pass and temporarily exposes it as Minecraft's main target. Two different target objects can have the same initial depth-buffer version. If Iris cached the native target and RenderCore later switches to its scaled target, Iris can receive a different depth texture ID with an equal version. Its current change test can miss that target switch and retain attachments referencing the previous depth texture.

This is a concrete structural mismatch in the inspected source. The exact visual/runtime symptoms still require an in-game test; do not describe them as confirmed without one.

### 4. Iris' final pass follows the currently installed main target

`FinalPassRenderer.renderFinalPass()` obtains `Minecraft.getInstance().getMainRenderTarget()` during the final pass and writes its final output to that target. It also reads its current dimensions there. This is compatible with the idea of an outer RenderCore target swap, provided Iris' depth and auxiliary attachments are synchronized first.

### 5. Iris notices scaled dimensions, but that does not solve target identity

`IrisRenderingPipeline.beginLevelRendering()` calls `RenderTargets.resizeIfNeeded()` with the current main target's dimensions. A changed render scale can therefore trigger Iris' size-dependent reallocations. However, the depth reattachment decision is separately keyed to the per-target version, so a size change alone does not guarantee that the current depth texture is attached.

## Recommended integration strategy

1. Keep the generic RenderCore Hook SPI as the outer lifecycle contract; do not pretend it alone provides Iris compatibility.
2. Build an optional, version-gated Iris mixin at the `RenderTargets.resizeIfNeeded()` boundary. It should detect a changed depth texture ID even when the per-target version is unchanged, and make Iris execute its existing owned-framebuffer reattachment path.
3. Prefer an upstream Iris fix or supported Iris extension that treats a changed depth texture ID as a depth attachment change, in addition to checking the version counter.
4. Avoid calling Iris' internal pipeline methods manually, replacing its pipeline, or taking ownership of Iris' framebuffer objects.
5. The adapter must be fail-closed: if the expected Iris target/method/fields are unavailable, RenderCore scaling should remain disabled while Iris is active; native rendering must continue.
6. Runtime-test shader-pack enabled/disabled transitions, target resize, render-scale changes, dimension changes, shader reload, Fabulous transparency, hand rendering, and shutdown.

## Source references

All references below point to the Iris `1.21.1` branch:

- [IrisApi.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/api/java/net/irisshaders/iris/api/v0/IrisApi.java)
- [PipelineManager.java](https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline/PipelineManager.java)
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
