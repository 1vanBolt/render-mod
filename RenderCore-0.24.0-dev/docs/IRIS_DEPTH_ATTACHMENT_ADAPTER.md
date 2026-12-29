# Iris depth attachment adapter

Status: source-audited prototype for Iris 1.21.1. CI covers compilation and dependency-light decision tests; live Mixin application, GL state, shader packs and Minecraft runtime behavior remain unverified.

## Root cause

Iris 1.21.1 `RenderTargets.resizeIfNeeded()` caches `currentDepthTexture` and `cachedDepthBufferVersion`. Its reattachment branch is entered when the version changes, not merely when the active main depth texture ID changes. RenderCore can switch Minecraft's main target to a different target whose per-target version is equal to the cached version.

The method signature and private fields were checked against the Forge/Iris 1.21.1 source: `boolean resizeIfNeeded(int newDepthBufferVersion, int newDepthTextureId, int newWidth, int newHeight, DepthBufferFormat newDepthFormat, PackDirectives packDirectives)`. The adapter uses the matching `CallbackInfoReturnable<Boolean>` injection. The method updates the current texture/version and reattaches owned framebuffers when its version comparison detects a change.

## Iris adapter

- An optional `@Pseudo` mixin observes `RenderTargets.resizeIfNeeded()` at both `HEAD` and `RETURN`.
- The bridge compares the incoming depth texture ID and version with Iris' cached fields.
- If the texture identity changed but the version did not, it changes the cached version for this call so Iris follows its own reattachment path.
- If the version already changed, Iris' normal path is used.
- The bridge clears its ready flag at `HEAD` and marks itself ready only at the method's normal `RETURN`. If Iris throws during reattachment, readiness remains false and active shader packs keep RenderCore scaling native. Unknown API state and reflective failures also fail closed.

## Distant Horizons attachment restoration

Iris 1.21.1's `DHCompatInternal.reconnectDHTextures(int)` is a `void` method with a private `int storedDepthTex` cache; it only reattaches DH's depth texture when `storedDepthTex != depthTex`. However, Iris' `RenderTargets.resizeIfNeeded()` iterates all owned framebuffers and may replace the depth attachment on DH-owned framebuffers too. If the DH texture ID did not change, DH can skip restoring its attachment.

RenderCore therefore tracks every Iris reattachment transition (both version changes and target-identity changes). A second optional mixin observes Iris' `DHCompatInternal.reconnectDHTextures` call and invalidates `storedDepthTex` once when a restoration is pending. Iris' existing DH method then reattaches the current DH texture. The pending-restoration guard is cleared only at the reconnect method's normal `RETURN`; if the hook is missed or the method aborts, RenderCore keeps world scaling native.

This is a narrow compatibility bridge, not a general DH renderer rewrite. It must still be validated with the exact installed Iris/DH versions and shader pack.

## Validation

Smoke tests cover:
- unchanged texture/version;
- texture identity change with unchanged version;
- version change using Iris' normal reattachment path;
- unknown/unavailable Iris state;
- DH hook not yet verified;
- pending DH attachment restoration;
- Iris adapter readiness is confirmed only after a normal resize-method return.

CI does not validate mixin application, private-field access in the running client, framebuffer completeness, shader-pack behavior, or transitions between native/scaled targets.

## Runtime test matrix

1. Iris installed, shader pack disabled: RenderCore scaling should remain available.
2. Iris shader pack active without DH: first frame remains native until Iris hook verification; later frames may scale.
3. Iris + DH + shader pack: first frame remains native until both hooks are observed.
4. Toggle RenderCore scaling between native and scaled while the shader pack remains active.
5. Change render scale and window size.
6. Reload the shader pack, change dimensions/worlds, and close the client.
7. Verify DH terrain, water and generic framebuffer depth attachments still reference the DH depth texture after every Iris target reattachment.
8. Verify Iris-owned framebuffers reference the currently active Minecraft main depth texture.

Any missing hook or failed reflective check must preserve native rendering.