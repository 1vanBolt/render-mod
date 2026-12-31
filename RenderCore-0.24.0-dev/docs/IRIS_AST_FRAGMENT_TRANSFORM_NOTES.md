# Iris AST Fragment Transform Notes

Pinned source: `IrisShaders/Iris` commit `eb7afb99f747cc8ed5ee4072119539035d33cefd`, release-aligned with the Iris 1.8.14 source snapshot used by the RenderCore bridge audit.

## What Iris does

`TransformPatcher` uses `glsl-transformer` AST parsing and transformation, not a plain text rewrite. Its parser deliberately rejects unparsed preprocessor directives at this stage (only `#extension` and `#pragma` are allowed through), because preprocessing/parsing is expected to have happened earlier.

The patcher then applies version/profile handling, the relevant vanilla/core transformer, fragment compatibility transforms, texture transforms, and grouped compatibility/layout transforms. The public `patchVanilla(...)` API returns transformed source; it does not expose a caller-supplied AST mutation callback. The underlying AST transformer is private implementation state.

## Consequences for RenderCore

- Do not inject raw Flywheel `#include` directives or unresolved conditionals into Iris' post-preprocess AST path.
- Do not assume RenderCore can extend Iris' parser by calling `patchVanilla(...)` with an extra snippet; there is no public mutation callback.
- Do not reflectively mutate Iris' private static transformer without a version-specific compatibility gate.
- Do not patch the live GL shader after Iris has already compiled and linked it; that is too late to preserve Iris' ProgramSource/directive and sampler setup.

## Dependency status

RenderCore already declares `io.github.douira:glsl-transformer:3.0.0-pre3` as `compileOnly` and `testImplementation`, matching the version Iris 1.8.14 bundles. A separate AST adapter can therefore be implemented and smoke-tested without adding another parser dependency. The dependency being present is not itself proof that the needed AST construction/mutation API is understood or that the adapter is implemented.

## Safe prototype sequence

1. Capture preprocessed shaderpack vertex/fragment fixtures from the target Iris pipeline.
2. Build a separately owned GLSL AST transformation layer using the already pinned `glsl-transformer` API; do not reuse Iris' private static transformer instance.
3. Insert a Flywheel helper phase without creating a second `main()`.
4. Preserve shaderpack outputs, DRAWBUFFERS/RENDERTARGETS, blend/alpha semantics, and all existing directives.
5. Feed the transformed ProgramSource through Iris' ordinary `TransformPatcher.patchVanilla` path.
6. Verify the patched output and compile/link it under OpenGL 3.3 before changing the fail-closed fragment gate.

This is a source-level integration constraint, not proof that the prototype is implemented or that MakeUp works.
