# Iris/Flywheel per-draw uniform bridge

## Scope

`IrisFlywheelDrawUniforms` uploads per-draw values to a program owned by Iris. It is not a DrawManager and does not submit meshes, bind textures, configure material render state, or restore global GL state.

`IrisShaderInstanceGlProgram` owns the wrapper lifecycle only. Iris retains ownership of the ShaderInstance and native GL program; wrapper deletion invalidates the Flywheel-facing handle but does not close or delete the Iris program.

## Required call order

A future Iris-aware instanced DrawManager must use this order for each draw:

1. Resolve the program for the instance type, context shader, material, OIT mode and explicit shadow-pass state.
2. Skip `IrisUnavailableGlProgram.INSTANCE` before any bind or mesh submission.
3. Reject an `IrisShaderInstanceGlProgram` when `isAvailable()` is false.
4. Call `setAdditionUniform(material, mesh.baseVertex(), baseInstance, shadowPass)`.
5. Call `bind()`. This calls `ShaderInstance.apply()` first, then uploads the Iris/Flywheel bridge uniforms while the Iris program is current.
6. Call the Flywheel environment's `setupDraw(program)` and material render-state setup.
7. Bind the instance-buffer sampler and submit the draw.
8. Call `clear()` in a `finally` block so the ShaderInstance is unbound and pending per-draw state is discarded.

The order matters: uniform uploads before `ShaderInstance.apply()` would target whichever GL program happened to be current. The explicit shadow flag matters because Flywheel's `PipelineProgramKey` does not identify shadow rendering.

## Uniform contract

| Uniform | Source | Upload |
| --- | --- | --- |
| `iris_ProjMat` | Iris G-buffer projection, or shadow projection | mat4 |
| `iris_ModelViewMat` | Iris G-buffer model-view, or shadow model-view | mat4 |
| `iris_NormalMat` | inverse-transpose of selected model-view | mat3 |
| `atlasSize` | current material texture atlas dimensions | ivec2 |
| `_flw_baseVertex` | Flywheel mesh base vertex | uint, or int with Sable |
| `_flw_baseInstance` | Flywheel instance index | int |
| `_flw_packedMaterial` | Flywheel packed uber-shader and material properties | uvec2, or ivec2 with Sable |

Absent uniforms (location -1) are ignored, as required for shaderpack programs that optimize out unused values.

## Sable handling

The signed integer workaround is intentionally scoped to three Flywheel uniforms: base vertex, packed material, and `_flw_lightingSceneUniform` when Flywheel's environment setup uploads it through `GlProgram.setUInt`. It is selected when the Sable mod is loaded, matching the IrisFLW compatibility behavior for Veil's unsupported unsigned uniform path. Do not globalize this behavior to unrelated Iris or Flywheel uniforms.

This does not yet implement Sable's embedded-light scene ID, scene matrix, render-origin, sky-light scale, or the boolean-return validation around Sable light fetch functions. The parent intermediate shader factory now fails closed while Sable is loaded; the signed upload path is preparatory only.

## ShaderInstance safety and wrapper lifecycle

IrisFLW reports that Minecraft's `ShaderInstance.apply()` may dereference `MODEL_VIEW_MATRIX` even when the shaderpack optimized that uniform away. The wrapper installs the identity-matrix fallback when the field is null. RenderCore declares the required NeoForge access transformer in `src/main/resources/META-INF/accesstransformer.cfg` (`protected-f net.minecraft.client.renderer.ShaderInstance MODEL_VIEW_MATRIX`).

The wrapper never closes the Iris ShaderInstance or deletes its GL program. Its `delete()` invalidates only the Flywheel-facing handle. `isAvailable()` exposes that state, and `bind()/clear()` fail closed after invalidation. The DrawManager must still invalidate wrappers before Iris destroys the owning pipeline.

## Atlas behavior

For a `TextureAtlas`, the bridge reads the actual dimensions through Iris' `TextureAtlasAccessor`. Non-atlas textures use a 2048×2048 fallback, matching the existing IrisFLW reference behavior. This fallback is a compatibility default, not a general guarantee for arbitrary resource packs; a future DrawManager may want to make non-atlas dimensions explicit.

## DrawManager integration map

The Flywheel 1.0.7 instancing manager is a useful control-flow reference, but it cannot be reused directly because its `InstancedDrawManager` fields are private and its stock program provider compiles standalone GL programs. A RenderCore manager should own the same lifecycle explicitly:

| Flywheel phase | Required RenderCore behavior |
| --- | --- |
| `render(...)` preamble | Call `super.render`, update/delete empty instancers, sort draws, flush the mesh pool and light storage. |
| frame binding | Bind `Uniforms`, the extended-format VAO, light/overlay textures and the instance light buffers. |
| opaque submit | Resolve Iris program for instance/context/material/OIT-off/shadow role; skip sentinel or invalid wrapper; stage addition uniforms; `bind()`; `environment.setupDraw(program)`; material state; instance sampler; draw; clear in `finally`. |
| OIT submit | Do not route through Flywheel's standalone OIT programs. Add Iris-owned depth-range/coefficient/evaluate/composite passes or keep this path disabled. |
| crumbling | Preserve breaking texture selection and per-instance base index; bind `Samplers.CRUMBLING` and use the crumbling material/program role. |
| delete | Release instancers, meshes, buffers and VAO; invalidate all Flywheel wrappers before Iris destroys the owning pipeline. |
| fallback | Invalidate instancing programs and request a level renderer rebuild only when the fallback backend is known to be available. |

A key blocker is the mesh pool: stock Flywheel emits its compact internal vertex layout, while Iris' extended TERRAIN layout is 52 bytes. The custom DrawManager must use a real extended vertex ingestion/repacker before submission; changing only the shader program wrapper is insufficient. Sable remains gated independently until its dedicated vertex template and embedded-light scene state are implemented.

## Explicit non-goals

This bridge does not yet cover:

- OIT depth-range, coefficient generation, transmittance/depth reconstruction, evaluation or composite passes.
- Crumbling texture selection, blend override and progress-specific draw state.
- Instance-buffer and Iris sampler-unit collision handling.
- Flywheel light/overlay texture binding and material GL state.
- Sable embedded-light scene uniforms.
- Per-draw GL state snapshot/restore and exception-safe submission.
- Shadow pass lifecycle capture and reset.

The stock Flywheel DrawManager does not call this bridge. Do not install the intermediate compilation harness or enable a custom backend until a DrawManager owns all the paths above and skips the unavailable-program sentinel.


## Mesh ingestion and pool contract (verified against Flywheel 1.0.7)

The 52-byte mesh path is already implemented behind `FlywheelIrisMeshAbiGate`; it is not merely a planned stride change.

- `FlywheelMeshHelperMixin` intercepts Flywheel's `MeshHelper.blockVerticesToMesh` only when the complete extended ABI gate is ready and the source format is exactly Iris `TERRAIN` with the expected 52-byte stride.
- `FlywheelIrisVertexRepacker` converts Iris' native order (base 32 bytes, `mc_Entity` at 32, mid-UV at 36, tangent at 44, mid-block at 48) into RenderCore's Flywheel upload order (base 32 bytes, mid-UV at 32, packed tangent at 40, packed mid-block at 44, `mc_Entity` at 48).
- `FlywheelMeshPoolMixin` swaps the pool's upload `VertexView`, changes `PooledMesh.byteSize()` to 52 bytes per vertex, and binds the matching VBO stride/attributes. It uses typed Mixin shadows rather than IrisFLW's reflective field lookup.
- `FlywheelExtendedAttributeInputRewriter` changes the packed extension shader input to `vec4` and recovers tangent/mid-block with `floatBitsToInt`. This intentionally matches the float attribute pointer and avoids an integer/float vertex-input mismatch.
- The custom view now initializes its 20-byte extension lane to neutral values before every MeshPool mesh write. This protects ordinary meshes that only populate Flywheel's vanilla 32-byte prefix; Iris-repacked same-class views then copy all 52 bytes over those defaults.

This is still not an active backend. The shared gate remains false until an Iris-aware DrawManager explicitly enables the format before creating its MeshPool. Do not enable the flag manually or independently of backend lifecycle.

The byte-level repacker smoke test validates field movement and quantization. The extended-view smoke test additionally validates neutral defaults and Flywheel's same-class full-record copy path. Neither replaces a runtime test with Create/Aeronautics meshes under Iris and MakeUp.


## Fragment-stage blocker: fail closed

The intermediate linker receives both Flywheel vertex and fragment sources, but the current `IrisIntermediateShaderInstanceFactory` only composes the adapted Flywheel vertex stage with Iris' shaderpack fragment. It does **not** yet integrate Flywheel's material fragment shader, light shader, fog shader, cutout predicate, or the Flywheel output contract.

Using the Iris shaderpack fragment unchanged would silently discard Flywheel material semantics. Therefore `IrisFlywheelFragmentStageGate` currently rejects every non-empty Flywheel fragment source with `FRAGMENT_COMPOSITION_NOT_IMPLEMENTED`. This intentionally keeps shader creation unavailable until the fragment composition pipeline exists and is tested.

This is a correctness gate, not a temporary user-facing limitation to work around. Do not remove it merely to make the backend report as supported. The next compiler task must compose Flywheel's fragment pipeline with Iris directives, render targets, and shaderpack-specific output behavior before enabling DrawManager registration.
