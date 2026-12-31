# RenderCore extended Flywheel mesh ingestion (gated implementation)

## Implemented pieces

This branch adds the first guarded implementation of the three-part mesh-pool contract documented in `FLYWHEEL_IRIS_EXTENDED_MESH_POOL_CONTRACT.md`.

- `FlywheelIrisVertexRepacker.repackNative` adapts a direct Iris TERRAIN `ByteBuffer` into tracked native destination memory.
- `FlywheelIrisExtendedVertexView` is the shared 52-byte view used by MeshHelper and MeshPool. Matching class identity preserves Flywheel's native same-class `VertexView.write` copy.
- `FlywheelIrisVertexLayout` defines the ordered GL attribute layout. The packed extended vec4 uses `IntegerRepr.INT`, yielding `VertexAttribute.Int` / `glVertexAttribIPointer` for the GLSL `ivec4` input. The mc_Entity short pair remains a float-converted `vec2`.
- `FlywheelMeshHelperMixin` converts only direct buffers whose format object is exactly `IrisVertexFormats.TERRAIN`, whose stride is 52, and whose live Iris layout passes the layout guard.
- `FlywheelMeshPoolMixin` replaces the pool view at construction and binds stride 52 with the matching attribute list.
- `FlywheelPooledMeshMixin` changes the allocation byte size to 52 per vertex only for meshes allocated by a pool that actually received the extended view.
- `RenderCoreMixinPlugin` enables these mixins only when the exact Flywheel methods and fields are present.

## Per-pool safety

The pool's format is captured at construction. The MeshPool mixin records whether that instance installed the extended view; each PooledMesh receives the same stride marker when `alloc` returns. This avoids changing the allocation size of a pre-existing vanilla pool when the global backend gate changes later.

The extended ABI flag defaults to false. A future backend must set it before constructing its extended MeshPools. It must not disable the flag until all extended pools have been disposed. Shader reload/invalidation events deliberately do not reset the flag: changing the global flag while old 52-byte pools remain alive would desynchronize their allocation sizes and vertex-view formats.

## Fail-closed behavior

- Missing Iris shaderpack, wrong source format identity, wrong stride, or a failed Iris TERRAIN layout check leaves the original Flywheel MeshHelper method in control.
- The mixins are optional and are only applied after bytecode ABI preflight.
- A pool constructed before the backend gate is enabled remains a vanilla pool. Its meshes retain the vanilla allocation size and binding layout.
- The extended ABI remains disabled by default; this branch does not activate a backend.

## Still missing before activation

1. A custom Iris-aware Flywheel backend that sets the ABI flag only after successful shader/source/program gates.
2. A custom draw manager and complete Iris uniform/material/fog/light/OIT state binding.
3. Explicit pool disposal/recreation when the shaderpack or Iris pipeline changes.
4. Runtime validation of native memory ownership, MeshHelper conversion, PooledMesh allocation, GL integer attribute pointers, and moving/sub-level Create geometry on the exact NeoForge 1.21.1 stack.
5. In-game world, shadow, Sable, Veil, Create/Aeronautics and DH shaderpack tests.

Do not set `extendedVertexFormatActive=true` from diagnostics or a generic compatibility check. Only the future backend lifecycle may enable it after it owns the complete upload and draw path.
