# Flywheel / Iris extended mesh-pool contract

## Scope

This audit pins down the memory and GL invariants required before an Iris-aware Flywheel mesh pool can be enabled. It is based on Flywheel 1.21.1/dev and Iris Flywheel Compat reference revision `d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162`.

Relevant source references:

- Flywheel [MeshHelper](https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshHelper.java)
- Flywheel [MeshPool](https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MeshPool.java)
- Flywheel [VertexView](https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/common/src/lib/java/dev/engine_room/flywheel/lib/vertex/VertexView.java)
- Flywheel [InternalVertex](https://github.com/Engine-Room/Flywheel/blob/1.21.1/dev/common/src/backend/java/dev/engine_room/flywheel/backend/InternalVertex.java)
- IrisFLW [MixinMeshHelper](https://github.com/leon-o/iris-flw-compat/blob/d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162/src/main/java/top/leonx/irisflw/mixin/flw/vertex/MixinMeshHelper.java)
- IrisFLW [MixinPooledMesh](https://github.com/leon-o/iris-flw-compat/blob/d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162/src/main/java/top/leonx/irisflw/mixin/flw/MixinPooledMesh.java)
- IrisFLW [IrisMeshPool](https://github.com/leon-o/iris-flw-compat/blob/d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162/src/main/java/top/leonx/irisflw/backend/IrisMeshPool.java)
- IrisFLW [IrisInternalVertex](https://github.com/leon-o/iris-flw-compat/blob/d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162/src/main/java/top/leonx/irisflw/backend/IrisInternalVertex.java)
- IrisFLW [extended vertex input shader](https://github.com/leon-o/iris-flw-compat/blob/d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162/src/main/resources/assets/flywheel/flywheel/internal/iris_instancing/vertex_ext_input.vert)

## Required runtime path

The extension is a coordinated three-hook operation, not a single vertex-view replacement.

### 1. Mesh ingestion

Flywheel's `MeshHelper.blockVerticesToMesh` creates a `NoOverlayVertexView` and copies only the common 31-byte prefix from each input vertex. IrisFLW replaces the method when the extended format is active:

- Read `MeshData.DrawState` and source vertex count/stride.
- Read the Iris TERRAIN buffer, including the four extended fields.
- Allocate a tracked native block sized `vertexCount * 52`.
- Convert into one extended vertex-view implementation.
- Keep the `MemoryBlock` alive through `nativeMemoryOwner`.
- Return a `SimpleQuadMesh` backed by that view.

RenderCore's byte repacker describes the 52-byte field conversion, but its ByteBuffer-only entry point is not itself a MeshHelper integration. The live hook must validate the exact source format/stride before reading offsets.

### 2. Pooled allocation size

Flywheel's `MeshPool.uploadAll` sums `PooledMesh.byteSize()` to allocate its native upload block. The stock `PooledMesh.byteSize()` uses `InternalVertex.STRIDE` (36 bytes in the audited source).

If the pool's destination view is 52 bytes but `byteSize()` remains 36, `mesh.write(vertexView)` can write beyond the allocated block. IrisFLW therefore separately intercepts `PooledMesh.byteSize()` and returns `52 * vertexCount()`.

This hook is mandatory. A view replacement without the matching allocation-size override is memory-unsafe.

### 3. Mesh-pool view and GL binding

Flywheel's `MeshPool` owns a private final `vertexView`. Its constructor initializes the stock `InternalVertex.createVertexView()`. `uploadAll` writes every mesh into this field's view.

The pool's `bind()` also binds the VBO with `InternalVertex.STRIDE` and `InternalVertex.ATTRIBUTES`. Therefore the extension must coordinate:

- The pool's upload `vertexView` instance.
- The VBO binding stride (52).
- The extended attribute list in exactly the same order as the memory records.

IrisFLW uses reflection to replace the private view and subclasses `MeshPool` to override `bind()`. A RenderCore implementation should prefer guarded Mixin accessors/overrides where ABI validation permits, rather than silently relying on field-name reflection.

## 52-byte memory contract

The verified Iris 1.21.1 TERRAIN source record and IrisFLW extended destination record are:

| Field | Iris TERRAIN offset | Extended Flywheel offset | Bytes |
|---|---:|---:|---:|
| Position | 0 | 0 | 12 |
| Color | 12 | 12 | 4 |
| UV0 | 16 | 16 | 8 |
| Packed light | 24 | 24 | 4 |
| Packed normal | 28 | 28 | 4 |
| Mid-UV | 36 | 32 | 8 |
| Tangent | 44 | 40 | 4 |
| Mid-block | 48 | 44 | 4 |
| mc_Entity | 32 | 48 | 4 |
| **Total** | **52** | **52** | **52** |

The first 32 bytes are copied as the common position/color/UV/light/normal prefix. The remaining fields are reordered and repacked.

## Attribute pointer type audit

The IrisFLW reference source contains a source-level type mismatch worth avoiding in a fresh implementation:

- Its `IrisInternalVertex.EXT_LAYOUT` declares the packed `extend` vec4 using `FloatRepr.FLOAT`.
- Its `vertex_ext_input.vert` declares the corresponding `_flw_aExtended` input as `ivec4`.
- Flywheel `LayoutAttributes.attributes()` maps `FloatRepr` to `VertexAttribute.Float`; `GlVertexArrayGL3` binds that with `glVertexAttribPointer`.
- An integer shader input must use an integer vertex attribute binding (`glVertexAttribIPointer`), represented by Flywheel's `VertexAttribute.Int`.

This is a static source-contract mismatch, not a claim that a particular runtime stack has been observed crashing. RenderCore must not copy this declaration unchanged. For the packed 4×32-bit extended lane, the compatible Flywheel layout representation is `IntegerRepr.INT` (producing `VertexAttribute.Int`), matching GLSL `ivec4`. The two `mc_Entity` shorts remain a floating-point-converted `vec2` if that is the shader input contract.

## Copy optimization and view identity

Flywheel's `VertexView.write` uses a full-stride native `memCopy` only when source and destination view classes are identical. Otherwise it falls back to field-by-field `MutableVertexList` copying, which does not include Iris extended fields.

Therefore MeshHelper output and MeshPool destination must use the exact same extended view class. Matching only the stride is insufficient.

## Activation gates

Do not activate the extended path until all of these are implemented and verified together:

1. Exact Iris TERRAIN source format and offsets are validated.
2. MeshHelper allocates and populates the 52-byte extended view.
3. PooledMesh byte-size accounting uses 52 bytes per vertex.
4. MeshPool uses the same extended view class for upload.
5. MeshPool VBO binding uses stride 52 and matching attribute pointer types.
6. Source/destination view class identity preserves Flywheel's bulk-copy path.
7. Pool deletion, reload, and native-memory ownership are tested.
8. The custom shader program and draw manager consume the same attribute ABI.

Until then, keep the extended mesh path disabled and fail closed to the existing backend fallback.
