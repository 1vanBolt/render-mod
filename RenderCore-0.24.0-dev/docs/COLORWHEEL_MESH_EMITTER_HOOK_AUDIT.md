# Colorwheel mesh-emitter hook audit

Status: source-level comparison against Flywheel `1.21.1/dev`. The branch is not proven byte-identical to the packaged Flywheel `1.0.7-48` artifact.

## Confirmed source correspondence

Flywheel's NeoForge source defines `dev.engine_room.flywheel.lib.model.baked.NeoforgeMeshEmitter` as a subclass of `MeshEmitter` and implements `VertexConsumer`.

The inspected source contains these relevant methods:
- Inherited `MeshEmitter.prepareForBlock()`.
- Inherited `MeshEmitter.end(ImmutableList.Builder<Model.ConfiguredMesh>)`.
- `NeoforgeMeshEmitter.putBulkData(PoseStack.Pose, BakedQuad, float, float, float, float, int, int)`.
- `NeoforgeMeshEmitter.putBulkData(PoseStack.Pose, BakedQuad, float[], float, float, float, float, int[], int, boolean)`.

Colorwheel's `v10006.NeoforgeMeshEmitterMixin` targets the same class and instruments both `putBulkData` overloads immediately around the corresponding `BufferBuilder.putBulkData` calls. The captured local is the `BufferBuilder` returned by `getBuffer(quad)`, which is passed to the actual buffer call in the inspected Flywheel source.

Colorwheel also injects at TAIL of `prepareForBlock` and `end`; these are inherited public methods on the `MeshEmitter` superclass, not declared directly in `NeoforgeMeshEmitter`.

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
5. The inspected Flywheel branch confirms source shape only. Exact compatibility with Flywheel 1.0.7-48 remains unverified until its actual source/binary is inspected.

## Sources inspected

- Flywheel `NeoforgeMeshEmitter.java`: https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/NeoforgeMeshEmitter.java
- Flywheel `MeshEmitter.java`: https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshEmitter.java
- Colorwheel `NeoforgeMeshEmitterMixin.java`: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10006/NeoforgeMeshEmitterMixin.java
- Colorwheel `colorwheel.neoforge.mixins.json`: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/neoforge/src/main/resources/colorwheel.neoforge.mixins.json
