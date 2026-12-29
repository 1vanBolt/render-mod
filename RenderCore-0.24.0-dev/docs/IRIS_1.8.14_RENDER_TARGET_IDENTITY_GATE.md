# Iris 1.8.14-beta.1 render-target identity gate

Status: source-level compatibility audit for the RenderCore world-target swap. No runtime patch is proposed by this document.

## Why this is a gate

RenderCore's current `WorldRenderScaler.beginWorldPass()` replaces Minecraft's main render-target reference with a separate scaled `MainTarget`. At the end of `GameRenderer.renderLevel`, it restores the native target and composites the scaled world image into it.

This is a target-identity transition, not merely a resize of one target.

## Concrete Iris source path

The Iris 1.21.1 source branch exposes a specific version-only cache path:

1. `IrisRenderingPipeline` constructor reads the current Minecraft main target, captures its depth texture ID and its `iris$getDepthBufferVersion()`, and passes both into `new RenderTargets(...)`.
2. At `beginLevelRendering()`, Iris fetches `Minecraft.getInstance().getMainRenderTarget()` again. It reads the active target's depth texture ID and depth-buffer version, then calls `renderTargets.resizeIfNeeded(version, depthTextureId, width, height, ...)`.
3. `RenderTargets.resizeIfNeeded()` sets `recreateDepth = true`, updates `currentDepthTexture`, and reattaches owned framebuffer depth attachments **only when** `cachedDepthBufferVersion != newDepthBufferVersion`.
4. Iris' `MixinRenderTarget` owns the `iris$depthBufferVersion` counter. It increments the counter in `destroyBuffers()V` at HEAD. The counter is attached to each RenderTarget instance; the source does not increment it merely because Minecraft's main-target reference now points to a different RenderTarget object.

The method receives `newDepthTextureId` every frame, but the current source only adopts that ID inside the version-change branch. There is no independent `currentDepthTexture != newDepthTextureId` check in this method.

### RenderCore-specific failure scenario (conditional, source-derived)

If Iris creates its pipeline while the native target is active, it caches the native depth texture ID and version. If RenderCore later swaps Minecraft's main-target reference to a different scaled target whose Iris depth-version counter has the same value, Iris' next `beginLevelRendering()` sees the new texture ID but does not refresh `currentDepthTexture` or reattach its owned framebuffer depth attachments.

In that state:
- Minecraft's active main target is RenderCore's scaled target;
- Iris may still retain the previous target's depth texture ID in `RenderTargets.currentDepthTexture` and its owned FBO attachments;
- Iris later binds the active main target for normal world rendering, but depth-copy / gbuffer paths may still reference the stale depth attachment.

This is a strong, concrete compatibility hazard in the source design. It is not yet a runtime-confirmed RenderCore defect: the exact version values, initialization order, and published Iris 1.8.14-beta.1 binary must still be verified.

### Source revision confidence

The inspected Iris sources are from the repository's `1.21.1` branch. GitHub file history shows:
- `RenderTargets.java` last changed on that branch by commit `f0612f765a83fd0a299f7c202d065e995a44d893` (2024-08-22).
- `MixinRenderTarget.java` last changed on that branch by commit `d846ff811e28331981c8f28939a3b1c696175d0d` (2024-10-28).

This long-standing source implementation is relevant to the 1.21.1 line, but the published 1.8.14-beta.1 JAR has not been decompiled or byte-for-byte mapped to these source revisions in this audit. Treat source-to-artifact correspondence as high confidence, not proven.

## Upstream reports and corroborating implementation

Iris issue #3214 reports transparent world geometry and other rendering corruption after changing fullscreen scale with Iris 1.8.14-beta.1 and Sodium 0.8.12 on NeoForge 1.21.1. The report's author says the problem persists with or without DH in the tested setup. A later commenter describes the likely mechanism: Iris reattaches Minecraft's depth texture only when a version counter changes; that counter can signal buffer replacement on a target but not necessarily a switch to a different target object with an equal version. A shader reload forces the counter to change and temporarily repairs the state. The comment is a proposed explanation, not maintainer confirmation.

Iris issue #3448 separately reports that a render scaler with Iris + Sodium + Supplementaries can leave only the skybox visible with OpenGL errors. It has no comments or maintainer confirmation, so it is an unconfirmed report, not a proven general Iris defect.

### Separate DH depth-reattachment report (newer Iris line; do not conflate with 1.21.1)

Iris issue #3435 (opened 2026-10-20) documents a second, distinct depth-attachment lifecycle hazard on Minecraft 26.3 / Iris 1.11.7 / Sodium 0.9.2 / DH 3.3.4. When Iris reattaches the main target's depth texture to all owned framebuffers after a main-depth version change, DH-owned framebuffers can temporarily inherit Minecraft's depth texture. DH's reconnect path then checks only whether its own depth texture ID changed; if that ID is unchanged, it does not restore the DH attachment. The report's author verified a workaround that invalidates DH's remembered texture ID before reconnecting.

This report is **not evidence that the same defect exists in Iris 1.8.14-beta.1 or DH 3.4.1 on Minecraft 1.21.1**. It is a later-version example of a related but distinct invariant: framebuffer attachment ownership must be revalidated when the main depth target changes, even when a subsystem's own texture ID remains constant.

RenderCore's test plan should therefore distinguish two checks:
- **Iris main-depth identity:** after RenderCore swaps Minecraft's main target, Iris must reference the depth texture belonging to the active target.
- **DH-owned depth identity:** DH terrain/water/generic framebuffers must retain their own depth attachments after Iris performs any reattachment pass.

For the user's 1.21.1 stack, inspect the exact DHCompatInternal implementation bundled with the matching Iris 1.8.14-beta.1 build and DH 3.4.1 before proposing a mixin. Do not port the #3435 workaround or assume its line-level mechanism applies to this older branch.

Source: Iris issue #3435: https://github.com/IrisShaders/Iris/issues/3435
The current RenderScale source tree contains an Iris target compatibility mixin with this logic in `MixinIrisRenderTargets`:

```java
if (currentDepthTexture != depth && cachedDepthBufferVersion == version) {
    cachedDepthBufferVersion = version ^ 1;
}
```

It runs at the head of Iris `RenderTargets.resizeIfNeeded` and invalidates the cached version when the depth texture identity changes but the version remains equal.

Important limitation: in the inspected RenderScale source, this mixin is guarded by a version condition for Iris on Minecraft 26.3+, not by the 1.21.1 target used by this project. It is evidence of a recognized identity-vs-version cache problem in a later integration, not a drop-in 1.21.1 patch and not proof of Iris 1.8.14's exact implementation.

Sources:
- Iris `RenderTargets.java`: https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/targets/RenderTargets.java
- Iris `IrisRenderingPipeline.java`: https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/pipeline/IrisRenderingPipeline.java
- Iris `MixinRenderTarget.java`: https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/mixin/MixinRenderTarget.java
- Iris `Blaze3dRenderTargetExt.java`: https://github.com/IrisShaders/Iris/blob/1.21.1/common/src/main/java/net/irisshaders/iris/targets/Blaze3dRenderTargetExt.java
- Iris #3214: https://github.com/IrisShaders/Iris/issues/3214
- Iris #3448: https://github.com/IrisShaders/Iris/issues/3448
- RenderScale Iris target identity workaround: https://github.com/Zolo101/RenderScale/blob/stonecutter/src/main/java/dev/zelo/renderscale/mixin/compat/iris/MixinIrisRenderTargets.java
- RenderScale issue #59: https://github.com/Zolo101/RenderScale/issues/59

## RenderCore implications

1. Treat main-target identity as part of the Iris compatibility contract. Equal dimensions and equal buffer-version counters are not enough to prove that Iris has attached the depth texture belonging to the currently active target.
2. Before enabling scaled rendering with Iris, establish how Iris 1.8.14-beta.1 tracks Minecraft's main target and depth attachment across target swaps.
3. If Iris caches target/depth identity, implement a narrowly version-gated adapter only after inspecting the exact 1.8.14-beta.1 NeoForge bytecode/source descriptors. Do not copy the newer RenderScale mixin without verifying its target class, fields, method descriptor and cache semantics for 1.21.1.
4. Any invalidation must be bounded to an actual target identity transition and must not trigger shader reloads every frame.
5. The adapter must be fail-closed: if the exact Iris target API is absent or mismatched, disable RenderCore world scaling for that Iris session and preserve native rendering.
6. Verify shadow, hand, DH depth and final composite paths separately. A correct main-world depth attachment alone does not qualify those other passes.

## Required test matrix

- Iris 1.8.14-beta.1 + Sodium 0.8.15, scaling disabled vs 100%.
- Iris + MakeUp, RenderCore at 75%, 50%, 35%.
- Repeat with shader reload, window resize, fullscreen mode/resolution change, resource reload and dimension transition.
- Compare native and scaled depth attachment IDs and the active main-target object identity at each Iris pipeline resize/rebind point.
- Verify world geometry, translucent blocks, clouds/weather, entities, first-person hand, shadows and DH LOD depth/occlusion.
- Check OpenGL errors without consuming the shared GL error queue during ordinary operation; use a controlled diagnostic build or isolated instrumentation.

## Evidence classification

- **Confirmed source behavior:** RenderCore swaps the Minecraft main-target reference for a distinct scaled target during the world pass.
- **Confirmed Iris 1.21.1 branch behavior:** Iris caches the depth texture ID and only updates it / reattaches its FBOs when the per-target depth-version counter changes; that counter increments on `destroyBuffers`, not on a main-target reference swap.
- **Conditional risk, not yet runtime-confirmed:** a RenderCore target swap to an object with an equal Iris depth-version value can leave Iris using the old depth texture ID.
- **Reported upstream behavior:** Iris #3214 render corruption after fullscreen-scale changes on Iris 1.8.14-beta.1.
- **Community-proposed mechanism:** stale depth attachment when target identity changes without a version-counter change. The source path makes this mechanism plausible, but the issue thread does not contain maintainer confirmation.
- **Separate unconfirmed report:** render scaler + Iris + Sodium + Supplementaries can leave only sky visible (Iris #3448).
- **Not established:** exact correspondence between inspected branch source and the published 1.8.14-beta.1 NeoForge JAR; exact RenderCore runtime values/order; whether all shaderpack paths are affected.

No runtime code, mixins, dependencies, configuration or installed mods were changed for this audit.
