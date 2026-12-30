# Iris/Flywheel material sampler and texture-state ownership audit

## Status

Source audit only. No sampler allocation or material binding behavior is changed in this document. The Iris/Flywheel fragment gate remains fail-closed.

Targets:
- Iris 1.8.14 release-aligned source snapshot `eb7afb99f747cc8ed5ee4072119539035d33cefd`.
- Flywheel 1.0.7-48 source commit `dbc2c6318e7626298948e6d75734350a2cd99044`.
- OpenGL 3.3, Minecraft 1.21.1.

## Fixed unit map

Flywheel's `Samplers` and Iris' world sampler units overlap intentionally for the first three 2D textures:

| Unit | Flywheel | Iris | Target |
| --- | --- | --- | --- |
| T0 | `DIFFUSE` | `ALBEDO_TEXTURE_UNIT` | `sampler2D` |
| T1 | `OVERLAY` | `OVERLAY_TEXTURE_UNIT` | `sampler2D` |
| T2 | `LIGHT` | `LIGHTMAP_TEXTURE_UNIT` | `sampler2D` |
| T3 | `CRUMBLING` | dynamically allocated in world programs | `sampler2D` |
| T4 | `INSTANCE_BUFFER` | RenderCore external reservation | `usamplerBuffer` |
| T5 | `LIGHT_LUT` | RenderCore conditional reservation | `samplerBuffer` |
| T6 | `LIGHT_SECTIONS` | RenderCore conditional reservation | `samplerBuffer` |
| T7-T9 | OIT depth/coefficient/noise | dynamic Iris units unless reserved | OIT-only |

Flywheel's `internal/api_impl.frag` declares `flw_diffuseTex`, `flw_overlayTex`, and `flw_lightTex` as `sampler2D`. Iris' `WORLD_RESERVED_TEXTURE_UNITS` is exactly {0, 1, 2}. The three Flywheel sampler uniforms can therefore share those units without a cross-type sampler conflict, provided the actual texture bound to each unit is the texture expected by both programs.

The current sampler bridge's T4-T6 handling is distinct and remains correct: T4 is always active for the stable instancing signature, T5/T6 only when the corresponding samplerBuffer uniform is active. OpenGL texture target bindings are independent; the conflict is active sampler uniforms of incompatible types assigned to the same image unit.

## Actual Iris binding order

Iris' `ExtendedShader.apply()` calls `setupTextures()` before sampler/uniform updates. `setupTextures()` binds:
- `RenderSystem.getShaderTexture(0)` to Iris ALBEDO T0;
- slot 1 to OVERLAY T1;
- slot 2 to LIGHTMAP T2.

Then `updateUniforms()` invokes `samplers.update()`, including dynamic/custom texture sampler bindings.

The current RenderCore draw wrapper calls `program.bind()` (which applies the Iris ShaderInstance) before the Flywheel material setup callback.

Flywheel's `MaterialRenderState.setupTexture(material)` then:
1. calls `material.texture()` and gets its texture ID;
2. changes the texture's filtering through `texture.setFilter(material.blur(), material.mipmap())`;
3. calls `RenderSystem.setShaderTexture(0, textureId)`;
4. binds that texture on the currently active unit, normally T0 through `Samplers.DIFFUSE`.

Consequences:
- `flw_diffuseTex` and Iris `gtexture` can safely share T0 only when they are intended to sample the same material texture.
- Flywheel's post-bind material setup can overwrite a custom Iris texture override for `gtexture` that was installed by `CustomTextureSamplerInterceptor` during Iris' sampler update.
- The material setup also mutates the shared texture filtering state, which may affect shaderpack sampling.
- T1/T2 are simpler: Iris binds the vanilla overlay/lightmap texture slots there, and Flywheel's overlay/light samplers are also `sampler2D`. They may share the same target bindings, but this must be validated for each material/pass.

## Why simply reserving T10 is not enough

A dedicated Flywheel diffuse unit (candidate T10) would avoid clobbering Iris' T0 custom texture override, but three pieces must change together:

1. Flywheel's `PipelineCompiler` post-link callback calls `GlProgram.setSamplerBinding("flw_diffuseTex", Samplers.DIFFUSE)`. Merely assigning `flw_diffuseTex` to T10 in Iris' `ProgramSamplers.Builder` is insufficient: the Flywheel post-link callback runs after the Iris program is created and can overwrite the uniform assignment when it binds the wrapper.
2. `MaterialRenderState.setupTexture` still binds the material texture to T0 and changes `RenderSystem` shader texture slot 0. A separate T10 sampler would still read the wrong texture unless the Iris-backed draw path replaces this setup with a dedicated T10 binder that does not mutate slot 0.
3. Texture filtering must not mutate a texture shared with the shaderpack. The T10 path needs a sampler-object policy or a save/restore strategy for the texture's filter parameters.

A valid T10 implementation therefore needs a coordinated program-sampler override, a Flywheel-specific material texture binder, active-texture restoration, filtering ownership, and tests. Do not land a T10-only reservation as a partial fix.

## Tier 1 policy implications

Until a separate diffuse sampler path is implemented, a Tier 1 candidate must explicitly prove:
- the material texture and Iris albedo binding are intentionally the same for this draw;
- no shaderpack custom texture override for `gtexture` is being overwritten;
- the filter state applied by Flywheel is compatible with Iris' expected sampling;
- overlay/lightmap aliases use the correct Iris world textures;
- the selected material does not use crumbling or OIT.

If the adapter cannot prove those conditions from the active shaderpack and actual draw material, it must reject the draw. A resource identifier such as the block atlas is not enough by itself to prove that a shaderpack has no custom `gtexture` override.

## Exact source references

Flywheel:
- [Samplers.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/Samplers.java)
- [PipelineCompiler.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java)
- [MaterialRenderState.java](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/java/dev/engine_room/flywheel/backend/engine/MaterialRenderState.java)
- [api_impl.frag](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/api_impl.frag)

Iris:
- [IrisSamplers.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/samplers/IrisSamplers.java)
- [ExtendedShader.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/programs/ExtendedShader.java)
- [ProgramSamplers.java](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/gl/program/ProgramSamplers.java)

## CI branch note

The stacked sampler-bridge base branch is included in the RenderCore build workflow's pull-request base filter so this audit PR receives the same build validation as its parent.

## Decision

Do not change T0-T2 bindings in the current sampler reservation PR based on unit-number overlap alone. The units are compatible at the OpenGL sampler-type level, but texture ownership/order and custom overrides must be handled together. Keep the current T4-T6 buffer reservations, and keep the fragment/material path fail-closed until the diffuse binding contract is implemented.
