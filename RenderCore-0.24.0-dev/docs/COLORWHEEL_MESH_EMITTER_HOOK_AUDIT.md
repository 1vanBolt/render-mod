# Colorwheel mesh-emitter hook audit

Status: source-level comparison against the Flywheel 1.21.1/dev tree. The published Flywheel NeoForge 1.21.1 artifact 1.0.7-48 is listed by Maven Repository as dated 2026-09-20; Flywheel's version-bump commit to 1.0.7 is also dated 2026-09-20. The matching source snapshot is a strong release-time reference, but this is not bytecode verification of the published JAR.

## Release-time source correlation

- Flywheel commit `dbc2c6318e7626298948e6d75734350a2cd99044` changed `flywheel_version` from `1.0.6` to `1.0.7` on 2026-09-20.
- The Flywheel `1.21.1/dev` source history includes merge commit `9189ad50d1b7bf59873043ebf06c21894b551573` on the same date.
- Maven Repository lists `flywheel-neoforge-1.21.1:1.0.7-48` on 2026-09-20.
- The release-time source at `9189ad50...` contains the same relevant class/method structure as the inspected current `1.21.1/dev` source.
- This date correlation does not prove that the published binary was built from that exact commit. The JAR itself and its bytecode still need inspection.

## Confirmed source correspondence

Flywheel's NeoForge source defines `dev.engine_room.flywheel.lib.model.baked.NeoforgeMeshEmitter` as a public class extending package-private `MeshEmitter` and implementing `VertexConsumer`.

Relevant methods in the release-time source:
- Inherited public `MeshEmitter.prepareForBlock()V`.
- Inherited public `MeshEmitter.end(Lcom/google/common/collect/ImmutableList$Builder;)V`, with generic signature `ImmutableList.Builder<Model.ConfiguredMesh>`.
- `NeoforgeMeshEmitter.putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;FFFFII)V`.
- `NeoforgeMeshEmitter.putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;[FFFFF[IIZ)V`.

The class has a package-private constructor and private `getBuffer` overloads. `prepareForModelLayer(Z)V` is public. `prepareForBlock` and `end` are inherited, not declared directly by `NeoforgeMeshEmitter`.

Colorwheel's `v10006.NeoforgeMeshEmitterMixin` targets the same class and instruments both `putBulkData` overloads immediately around the corresponding `BufferBuilder.putBulkData` calls. The captured local is the `BufferBuilder` returned by `getBuffer(quad)`, which is passed to the actual buffer call in the inspected Flywheel source.

Colorwheel also injects at TAIL of inherited `prepareForBlock` and `end`.

## Important fail-soft detail

Although Colorwheel's Mixin config has `required: true` and global `defaultRequire: 1`, the mesh-emitter injections explicitly use:
- `require = 0`
- `LocalCapture.CAPTURE_FAILSOFT` for local-capturing hooks
- `@Pseudo` on the mixin target.

Therefore these particular injections are intentionally fail-soft if an injection point or captured local does not match. This does not make the entire Colorwheel mixin config universally fail-safe: other mixins may still use the global required injector count, and class loading/version detection has its own failure modes.

## RenderCore implications

1. The hook design is narrowly scoped: preserve Flywheel's existing mesh emission and add block-sensitive metadata around buffer writes.
2. Both `putBulkData` overloads must be handled; instrumenting only the simple overload would silently omit the array-brightness path.
3. The captured `BufferBuilder` local is a fragile ABI point even with fail-soft capture. For RenderCore, prefer a version adapter with explicit runtime method/descriptor validation and diagnostics before enabling the bridge.
4. Test metadata begin/end pairing on exceptions and null-buffer paths. Colorwheel's hooks wrap the buffer call but should not be assumed to prove all exceptional paths are balanced.
5. The release-time source correlation materially narrows the uncertainty, but exact compatibility with the packaged 1.0.7-48 binary remains unverified until its class files are inspected.

## Sources inspected

- Flywheel version bump commit: https://github.com/Engine-Room/Flywheel/commit/dbc2c6318e7626298948e6d75734350a2cd99044
- Flywheel release-time source snapshot: https://github.com/Engine-Room/Flywheel/tree/9189ad50d1b7bf59873043ebf06c21894b551573
- Flywheel `NeoforgeMeshEmitter.java`: https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/NeoforgeMeshEmitter.java
- Flywheel `MeshEmitter.java`: https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshEmitter.java
- Colorwheel `NeoforgeMeshEmitterMixin.java`: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10006/NeoforgeMeshEmitterMixin.java
- Colorwheel `colorwheel.neoforge.mixins.json`: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/neoforge/src/main/resources/colorwheel.neoforge.mixins.json
- Maven artifact date: https://mvnrepository.com/artifact/dev.engine-room.flywheel/flywheel-neoforge-1.21.1/1.0.7-48


## Additional Mixin 0.8.7 target-resolution finding

The two terrain lifecycle injections require a separate qualification from the source-level method inventory above.

Colorwheel's \`NeoforgeMeshEmitterMixin\` targets \`dev.engine_room.flywheel.lib.model.baked.NeoforgeMeshEmitter\`, but its \`prepareForBlock\` and \`end\` injections name methods declared by the superclass \`MeshEmitter\`, not by the target class itself.

The Mixin 0.8.7 implementation resolves injector method selectors through \`MixinTargetContext.findMethod\`, which delegates to \`TargetClassContext.findMethod\`. \`TargetClassContext.findAliasedMethod\` iterates the target \`ClassNode.methods\` and registered mixin methods; it does not walk the Java superclass hierarchy. The relevant implementation is visible in the pinned Mixin 0.8.7 source:
- https://github.com/SpongePowered/Mixin/blob/0.8.7/src/main/java/org/spongepowered/asm/mixin/transformer/MixinTargetContext.java#L1079-L1090
- https://github.com/SpongePowered/Mixin/blob/0.8.7/src/main/java/org/spongepowered/asm/mixin/transformer/TargetClassContext.java#L296-L324

NeoForge 21.1.265's dependency metadata identifies the runtime Mixin family as 0.8.7 (\`net.fabricmc:sponge-mixin:0.16.4+mixin.0.8.7\`); an example 21.1.265 startup log also reports Mixin 0.8.7:
- https://mvnrepository.com/artifact/net.neoforged/neoforge/21.1.265/dependencies
- https://mclo.gs/rBjo6cF

**Result:** against this Mixin implementation, those two selectors cannot resolve inherited-only \`MeshEmitter\` methods while the mixin target remains \`NeoforgeMeshEmitter\`. Their explicit \`require = 0\` means the missing method target does not fail the mixin application. This is stronger than a generic local-capture risk: the terrain lifecycle hooks appear not to be installed at all. Since \`colorwheel$isTerrain\` is set true only by the \`prepareForBlock\` hook, it remains at its default false in this path; the intended reset hook on \`end\` is likewise absent. This is a source/transformer-level conclusion for Mixin 0.8.7, not a report of a captured runtime trace from the packaged mod set.

A correct hook must target the declaring superclass method (or use another verified injection seam where the method is actually declared). A fix should validate the transformed class and confirm exactly one begin/reset hook is active; simply changing \`require\` is not a functional repair if the selector still targets a method absent from the target class.

## Iris BlockSensitiveBufferBuilder method-dispatch scope

The inspected Iris 1.21.1 source declares five abstract methods on \`BlockSensitiveBufferBuilder\`: \`beginBlock\`, \`overrideBlock\`, \`restoreBlock\`, \`endBlock\`, and \`ignoreMidBlock\`. Colorwheel's emitter mixin implements only \`beginBlock\` and \`endBlock\`.

However, the relevant dispatch path matters. Colorwheel's NeoForge \`ModelBlockRendererMixin\` wraps \`tesselateBlock\` and calls only \`beginBlock\` before the original call and \`endBlock\` in a \`finally\` block on the supplied \`VertexConsumer\`. That is the path through which a Flywheel \`NeoforgeMeshEmitter\` is passed as a consumer:
- https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/mc/ModelBlockRendererMixin.java
- https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/vertices/BlockSensitiveBufferBuilder.java

The inspected Iris \`overrideBlock\` / \`restoreBlock\` call sites are in fluid-renderer and Sodium-specific vertex-encoder paths, which operate on their own renderer/encoder objects rather than the Flywheel \`NeoforgeMeshEmitter\` passed through Colorwheel's \`tesselateBlock\` wrapper. The inspected Iris source did not show \`ignoreMidBlock\` being dispatched to this emitter. Therefore, the additional interface methods are **not currently demonstrated to cause an AbstractMethodError on this emitter path**. This does not prove that no future or uninspected integration path can invoke them; exact Iris 1.8.14-beta.1 artifact call sites remain unverified.

The important asymmetry is:
- \`beginBlock\` / \`endBlock\`: directly called on the emitter in the Colorwheel block-tessellation path.
- \`overrideBlock\` / \`restoreBlock\`: present in the interface and used by separate fluid/Sodium adaptation paths; no emitter dispatch established.
- \`ignoreMidBlock\`: declared and implemented by Iris' BufferBuilder mixin, but no dispatch to the Flywheel emitter established.

Do not claim a confirmed interface incompatibility or add speculative no-op implementations solely from the interface shape. Verify call receivers in the exact Iris beta artifact before changing the adapter contract.
