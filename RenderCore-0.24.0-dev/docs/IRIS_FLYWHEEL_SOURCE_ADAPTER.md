# Iris/Flywheel Source Adapter

Status: implementation scaffold; not an active Flywheel backend.

This document tracks the adapter contract for the stacked implementation PR; it is not a user-facing configuration guide. CI now includes the lifecycle-foundation branch as a valid pull-request base so this stacked layer can be built independently.

## Program selection

The adapter deliberately tracks two Iris program IDs:

| Flywheel context | Source program | Derived Iris program |
| --- | --- | --- |
| Ordinary block | `Block` | `Block` |
| Embedded / moving block | `Block` | `Terrain` |
| Crumbling | `DamagedBlock` | `DamagedBlock` |
| Any shadow pass | `Shadow` | `Shadow` |

The distinction for embedded geometry matches the upstream Iris/Flywheel integration: the Block source is the template, while Iris creates the derived shader under the Terrain program identity. Shadow selection takes precedence over all non-shadow roles.

## Source preservation

`IrisProgramSourceResolver` captures the exact active `IrisRenderingPipeline` instance and its lifecycle generation. Shader creation rejects the result if the active pipeline changes or the captured generation becomes stale.

`IrisProgramSourceAdapter` replaces only the vertex stage. It retains the shaderpack fragment and geometry stages, and reuses the original `ProgramDirectives` through Iris' public `ProgramSource.withDirectiveOverride` API. This preserves the resolved draw-buffer, blend, alpha-test, viewport, mipmap and flip settings without depending on private `ShaderProperties` fields.

Tessellation control/evaluation stages are rejected. There is no Flywheel adaptation for those stages yet; silently dropping or passing through an unsupported stage would risk linking an invalid pipeline.

## Shader ownership and lifecycle

The shader factory delegates compilation to Iris' own `IrisRenderingPipeline.createShader` / `createShadowShader` methods. Iris adds the resulting `ShaderInstance` to its `loadedShaders` set and owns its destruction.

Consequently, a Flywheel cache disposer may release only RenderCore/Flywheel wrapper state. It must not call `ShaderInstance.close()` or delete the underlying OpenGL program. Iris closes those shaders when their owning pipeline is destroyed.

Lifecycle callbacks only mark caches stale. They do not perform GL work from reload callbacks.

## Vertex-source preflight

The current preflight is intentionally lexical, not a GLSL parser. It checks for:
- a non-empty source with a `#version` directive;
- exactly one unambiguous `void main(...)` definition;
- a `gl_Position` identifier.

This catches malformed or obviously incomplete composed sources before asking Iris to compile them. It does not prove GLSL semantic correctness, attribute compatibility, or shaderpack behavior.

## Extended terrain vertex layout guard

The adapter now checks the live `IrisVertexFormats.TERRAIN` stride and element offsets before creating a shader. The expected 52-byte layout is Position 0, Color 12, UV0 16, UV2 24, Normal 28, `mc_Entity` 32, `mc_midTexCoord` 36, tangent 44 and mid-block 48. A mismatch fails closed. This validates Iris' format ABI only; it does not yet convert Flywheel meshes into this layout.

## Not implemented yet

- Flywheel vertex-template composition and Iris builtin/attribute remapping;
- Iris extended terrain vertex-format population from Flywheel mesh data;
- a custom Flywheel backend and draw manager;
- Flywheel material, instance, atlas, shadow and OIT uniform binding;
- runtime verification with Iris 1.8.14, Sodium 0.8.15, Flywheel 1.0.7-48, Create, Sable, DH and MakeUp.

The bridge must remain inactive until these pieces are implemented and tested. If any capability or ABI check fails, the normal Flywheel backend selection/fallback must remain in control.
