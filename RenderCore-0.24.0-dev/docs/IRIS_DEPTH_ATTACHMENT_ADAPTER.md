# Iris depth attachment adapter

Status: prototype implementation for Iris 1.21.1. Source-level behavior and the decision helper are covered by CI smoke tests; Minecraft runtime behavior has not been validated.

## Why this adapter exists

Iris 1.21.1 caches the main depth texture ID and a per-RenderTarget depth-buffer version in `RenderTargets`. Its `resizeIfNeeded()` path reattaches Iris-owned framebuffers when the version changes, but a different texture ID with the same version is not enough to trigger that path.

RenderCore can temporarily switch Minecraft's main target between the native target and its scaled world target. Those distinct targets can carry equal initial version values. A cached Iris pipeline can therefore retain framebuffer attachments to the previous target.

## Implementation

- `IrisRenderTargetsMixin` is an optional `@Pseudo` mixin targeting Iris' private `RenderTargets.resizeIfNeeded()` method. It adds no compile-time dependency on Iris.
- `IrisDepthAttachmentCompat` reads Iris' private `currentDepthTexture` and `cachedDepthBufferVersion` fields reflectively. If the texture ID changed while the version stayed equal, it makes the cached version differ for the duration of Iris' existing method call.
- Iris then follows its own version-mismatch path, stores the real version and reattaches its own framebuffer depth attachments. RenderCore does not take ownership of Iris framebuffers.
- The adapter is fail-closed. While an Iris shader pack is active, RenderCore keeps world scaling native until the mixin has successfully observed the target layout. If the Iris API cannot be queried, the mixin never runs, or the expected fields are inaccessible, scaling remains disabled.
- With Iris installed but no shader pack active, this guard does not block RenderCore scaling.

## Validation

The smoke test covers the identity/version decision:

- same texture + same version: no forced reattachment;
- different texture + different version: Iris' normal reattachment path is sufficient;
- different texture + same version: force Iris' existing reattachment path.

CI compilation and this smoke test do not validate Mixin application, reflective access under a live modpack, GL framebuffer state, shader packs, or runtime transitions.

## Runtime test matrix

1. Iris installed, shader pack disabled: RenderCore scaling should remain available.
2. Enable a shader pack while in a world: first frame remains native until the adapter observes Iris' target; later frames may scale.
3. Toggle RenderCore scaling between native and scaled while the shader pack stays enabled.
4. Change render scale and window size.
5. Reload the shader pack and change dimensions.
6. Change dimensions/worlds and close the client.
7. Confirm Iris' depth textures and all owned framebuffer attachments follow the currently installed main target.

If the adapter cannot establish its expected target layout, native rendering is the intended fallback.
