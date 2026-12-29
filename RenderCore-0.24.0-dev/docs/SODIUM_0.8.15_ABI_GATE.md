# Sodium 0.8.15 ABI gate — RenderCore 0.26

Status: source-history audit for the user's target Sodium 0.8.15 on Minecraft 1.21.1 NeoForge. This is not a full runtime binary audit of every third-party mod.

## Findings

### 1. Sodium 0.8.14 contains a real interface/mixin-member rename

Sodium PR #3955, merged 2026-10-18 into the 1.21.1 stable branch, renamed a large set of Sodium-added members to use the `sodium$` prefix. The change covered 43 files and 283 additions / 278 deletions.

Examples:
- `VertexBufferWriter.push` -> `sodium$push`
- `VertexBufferWriter.canUseIntrinsics` -> `sodium$canUseIntrinsics`
- `ModelQuadView.getX/getY/getZ` -> `sodium$getX/sodium$getY/sodium$getZ`
- `ModelQuadView.getColor/getTexU/getTexV/getLight/getFlags/getSprite/getLightFace` -> corresponding `sodium$` names
- `BakedQuadView.getNormalFace/getFaceNormal/hasShade/hasAO` -> corresponding `sodium$` names
- Sodium-owned `@Unique` fields and helper methods in mixins were also renamed to avoid collisions.

This is not just a cosmetic source cleanup. Addons compiled against the old method names or injecting/capturing the old mixin-added members may fail linkage or injection when run with the renamed API. The exact impact depends on which Sodium internals an addon consumes.

Sources:
- Sodium PR #3955: https://github.com/CaffeineMC/sodium/pull/3955
- Merge commit: https://github.com/CaffeineMC/sodium/commit/272a4aa3792c5b06c5ec212a380779b103110a2a

### 2. Sodium 0.8.15 inherits that ABI state

The official Sodium 0.8.15 release commit is `8cd84c26d1c06a5816e9c6656945882a2e13f0a3`. Its direct parent is `ee21bac348a2e4bef8a35e0e548dc616c1eec492`; the release commit changes the version/changelog, while the parent adds compatibility metadata for Veil.

GitHub comparison confirms the 0.8.15 release commit is 13 commits ahead of the PR #3955 merge commit with no divergence. Therefore the `sodium$` rename is present in the 0.8.15 source history.

The 0.8.15 commit's direct parent also adds a NeoForge incompatibility constraint for Veil versions up to 4.5.2. The user's recorded Veil version is 4.6.0, which is above that declared cutoff. This only confirms that this particular metadata constraint does not classify Veil 4.6.0 as incompatible; it is not a blanket compatibility guarantee.

Sources:
- Sodium 0.8.15 release: https://github.com/CaffeineMC/sodium/commit/8cd84c26d1c06a5816e9c6656945882a2e13f0a3
- Direct parent / Veil constraint: https://github.com/CaffeineMC/sodium/commit/ee21bac348a2e4bef8a35e0e548dc616c1eec492
- 0.8.14 -> 0.8.15 release history comparison: https://github.com/CaffeineMC/sodium/compare/073c8f89b51fba612561f16c10fdc38c8c5745f8...8cd84c26d1c06a5816e9c6656945882a2e13f0a3

## RenderCore implications

1. Treat Sodium 0.8.15 as a distinct compatibility target, not as interchangeable with 0.6.13 or earlier 0.8 snapshots.
2. Avoid depending on Sodium-added `ModelQuadView`, `BakedQuadView`, `VertexBufferWriter` or Sodium mixin-added members in the core bridge contract unless a dedicated Sodium adapter validates the exact version and descriptors.
3. If an adapter must use these APIs, target the `sodium$` names for 0.8.14+ and isolate older names behind a separately verified adapter. Do not rely on remapping or reflection to make both families silently work.
4. Add an ABI fingerprint check for the exact Sodium artifact before enabling any Sodium-dependent integration.
5. The current RenderCore bridge design should prefer Flywheel/Iris-owned boundaries and keep Sodium-specific access isolated. This reduces exposure to Sodium's internal API churn.
6. Do not infer that Iris 1.8.14-beta.1 or Colorwheel 1.3.3 has been runtime-qualified against Sodium 0.8.15 solely because their dependency metadata permits Sodium 0.8 or because the game launches.

## Scope and limitations

- The PR #3955 diff and Sodium 0.8.15 commit history were inspected.
- This audit establishes that the renamed interface/mixin members are present in the 0.8.15 source history.
- It does not inspect every class file in the user's installed Sodium JAR.
- It does not prove which third-party mods link against the renamed members.
- It does not qualify Iris, Colorwheel, IrisFLW, Veil, Create, Sable or Aeronautics on the user's exact runtime.
- No code, dependencies, configs or installed mods were changed.
