# Iris/Flywheel per-draw uniform bridge

## Scope

`IrisFlywheelDrawUniforms` uploads per-draw values to a program owned by Iris. It is not a DrawManager and does not submit meshes, bind textures, configure material render state, or restore global GL state.

`IrisShaderInstanceGlProgram` owns the wrapper lifecycle only. Iris retains ownership of the ShaderInstance and native GL program; wrapper deletion invalidates the Flywheel-facing handle but does not close or delete the Iris program.

## Required call order

A future Iris-aware instanced DrawManager must use this order for each draw:

1. Resolve the program for the instance type, context shader, material, OIT mode and explicit shadow-pass state.
2. Skip `IrisUnavailableGlProgram.INSTANCE` before any bind or mesh submission.
3. Call `setAdditionUniform(material, mesh.baseVertex(), baseInstance, shadowPass)`.
4. Call `bind()`. This calls `ShaderInstance.apply()` first, then uploads the Iris/Flywheel bridge uniforms while the Iris program is current.
5. Call the Flywheel environment's `setupDraw(program)` and material render-state setup.
6. Bind the instance-buffer sampler and submit the draw.
7. Call `clear()` in a `finally` block so the ShaderInstance is unbound and pending per-draw state is discarded.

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

This does not yet implement Sable's embedded-light scene ID, scene matrix, render-origin, sky-light scale, or the boolean-return validation around Sable light fetch functions. Those belong to the embedded DrawManager/environment integration and remain unsupported here.

## Atlas behavior

For a `TextureAtlas`, the bridge reads the actual dimensions through Iris' `TextureAtlasAccessor`. Non-atlas textures use a 2048×2048 fallback, matching the existing IrisFLW reference behavior. This fallback is a compatibility default, not a general guarantee for arbitrary resource packs; a future DrawManager may want to make the non-atlas dimensions explicit.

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
