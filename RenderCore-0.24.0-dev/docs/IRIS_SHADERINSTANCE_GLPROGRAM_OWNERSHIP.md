# Iris ShaderInstance → Flywheel GlProgram ownership adapter

## Implemented

`IrisShaderInstanceGlProgram` is a thin Flywheel-facing wrapper around an Iris-owned Minecraft `ShaderInstance`.

- `bind()` delegates to `ShaderInstance.apply()`, so Iris/Minecraft applies its normal shader binding behavior.
- `clear()` delegates to `ShaderInstance.clear()`.
- Inherited Flywheel uniform helpers continue to address the underlying program handle.
- `delete()` invalidates only the wrapper's local handle. It deliberately does not call `glDeleteProgram` or `ShaderInstance.close()`.
- Iris remains responsible for destroying the actual shader when its owning `IrisRenderingPipeline` is destroyed.

This follows the ownership rule already used by `IrisFlywheelShaderFactory`: shader creation and lifetime belong to Iris; RenderCore may hold a temporary Flywheel adapter, but must not delete the underlying GL object.

## Not yet integrated

This wrapper is not yet returned by a custom `ProgramLinker`, and no Flywheel `CompilationHarness` or backend has been replaced. It does not provide the additional per-draw uniforms required by Flywheel's draw manager (base vertex/instance, material packing, atlas size, Iris projection/model-view/normal matrices), nor does it implement the shadow/OIT binding contract. The wrapper's `delete()` invalidates its local handle so a stale Flywheel cache entry cannot continue using it, but intentionally leaves the GL program alive for Iris to destroy.

Do not treat this class as a working renderer by itself. A future linker must also ensure that stale wrappers are removed on Flywheel compiler invalidation and Iris pipeline replacement, and that no wrapper is used after Iris destroys its owning pipeline.
