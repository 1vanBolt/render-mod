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
