# Iris/Flywheel per-draw uniform bridge

## Scope

`IrisFlywheelDrawUniforms` is the first concrete uniform upload layer for the future Iris-aware Flywheel instancing draw manager. It is intentionally separate from shader compilation and does not register or activate a backend.

The required order is:

1. Resolve an Iris-owned `ShaderInstance` for the Flywheel program role.
2. Stage material, mesh base vertex and base-instance index with `IrisShaderInstanceGlProgram.setAdditionUniform(...)`.
3. Call `bind(shadowPass)`. This calls `ShaderInstance.apply()` first, then uploads Flywheel/Iris bridge uniforms while the Iris program is bound.
4. Call the active Flywheel environment's `environment.setupDraw(program)` after bind. It supplies per-environment values such as `flw_ModelViewProjMat` and `_flw_lightingSceneUniform`; the Sable-specific `setUInt` override is needed here.
5. Apply `MaterialRenderState`, bind the instance-buffer sampler and required light/overlay textures, then submit the Flywheel mesh/instance draw.
6. Call `clear()` to restore Minecraft's shader binding convention.

## Uniform contract

| Uniform | Source | Upload |
| --- | --- | --- |
| `iris_ProjMat` | Iris G-buffer projection, or `ShadowRenderer.PROJECTION` for shadow | mat4 |
| `iris_ModelViewMat` | Iris G-buffer model-view, or `ShadowRenderer.MODELVIEW` for shadow | mat4 |
| `iris_NormalMat` | inverse-transpose of selected model-view | mat3 |
| `_flw_baseVertex` | Flywheel mesh allocation base vertex | uint normally, int with Sable |
| `_flw_baseInstance` | selected instance index | int |
| `_flw_packedMaterial` | `MaterialEncoder.packUberShader` and `packProperties` | uvec2 normally, ivec2 with Sable |
| `atlasSize` | active texture atlas dimensions; 2048×2048 fallback for non-atlas textures | ivec2 |

Absent/optimized-out uniforms have location -1 and are skipped.

The signed/unsigned exception is deliberately limited to Flywheel-specific uniforms and mirrors IrisFLW's Sable compatibility rule. In addition to the packed base-vertex/material fields above, `IrisShaderInstanceGlProgram.setUInt` maps only `_flw_lightingSceneUniform` to `setInt` when Sable is loaded; Flywheel's environment setup can upload this field after program bind. It must not be generalized to unrelated shader uniforms. Sable's presence is checked through NeoForge's loaded-mod list.

## ShaderInstance safety

IrisFLW reports that Minecraft's `ShaderInstance.apply()` may dereference `MODEL_VIEW_MATRIX` even when the shaderpack optimized that uniform away. The constructor therefore installs the same identity-matrix fallback when the field is null. RenderCore declares the required NeoForge access transformer in `src/main/resources/META-INF/accesstransformer.cfg` (`protected-f net.minecraft.client.renderer.ShaderInstance MODEL_VIEW_MATRIX`), matching IrisFLW's access requirement. Iris still owns the ShaderInstance and GL program; the RenderCore wrapper never closes the shader or deletes the GL program.

## Activation blockers

This helper is not yet a renderer. A future DrawManager must still:

- Skip `IrisUnavailableGlProgram.INSTANCE` before binding or drawing, and reject an `IrisShaderInstanceGlProgram` when `isAvailable()` is false. The wrapper's own `bind/clear` methods also fail closed after invalidation.
- Call `setAdditionUniform` for every draw and pass the correct shadow flag to `bind(boolean)`.
- Call `environment.setupDraw(program)` after every program bind and before submission; it supplies Flywheel's environment-specific matrices/lighting uniforms.
- Bind Flywheel's instance buffer, light/overlay textures and per-environment state.
- Preserve material render state and restore GL state on every exit path.
- Implement or safely disable OIT passes.
- Preserve crumbling texture selection and base-instance semantics.
- Rebuild program wrappers when Iris pipeline generation changes and invalidate them before pipeline destruction.

No runtime OpenGL test is claimed. The helper has only compile-level validation pending; target testing must use the 1.21.1 NeoForge + Iris 1.8.14 + Sodium + Sable/Veil configuration, then MakeUp shaderpack and Create/Aeronautics moving contraptions. Do not enable the backend until those tests pass.


## DrawManager integration map

The Flywheel 1.0.7 instancing manager is a useful control-flow reference, but it cannot be reused directly because its `InstancedDrawManager` fields are private and its stock program provider compiles standalone GL programs. A RenderCore manager should own the same lifecycle explicitly:

| Flywheel phase | Required RenderCore behavior |
| --- | --- |
| `render(...)` preamble | Call `super.render`, update/delete empty instancers, sort draws, flush the mesh pool and light storage. |
| frame binding | Bind `Uniforms`, the extended-format VAO, light/overlay textures and the instance light buffers. |
| opaque submit | Resolve Iris program for instance/context/material/OIT-off/shadow role; skip sentinel or invalid wrapper; stage addition uniforms; `bind(shadow)`; `environment.setupDraw(program)`; material state; instance sampler; draw; clear in `finally`. |
| OIT submit | Do not route through Flywheel's standalone OIT programs. Add Iris-owned depth-range/coefficient/evaluate/composite passes or keep this path disabled. |
| crumbling | Preserve breaking texture selection and per-instance base index; bind `Samplers.CRUMBLING` and use the crumbling material/program role. |
| delete | Release instancers, meshes, buffers and VAO; invalidate all Flywheel wrappers before Iris destroys the owning pipeline. |
| fallback | Invalidate instancing programs and request a level renderer rebuild only when the fallback backend is known to be available. |

A key blocker is the mesh pool: stock Flywheel emits its compact internal vertex layout, while Iris' extended TERRAIN layout is 52 bytes. The custom DrawManager must use a real extended vertex ingestion/repacker before submission; changing only the shader program wrapper is insufficient. Sable remains gated independently until its dedicated vertex template and embedded-light scene state are implemented.
