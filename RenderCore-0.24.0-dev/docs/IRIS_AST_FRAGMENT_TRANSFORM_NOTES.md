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


## Prototype status (RenderCore PR #95)

An isolated `IrisFragmentAstComposer` probe now exercises the pinned AST API without touching the live shader factory:

- reads the preprocessed fragment's `#version` and configures the parser lexer for that GLSL version;
- parses a translation unit and requires exactly one top-level `main` definition;
- rejects any existing use/declaration of its reserved helper identifier;
- inserts a helper function at `ASTInjectionPoint.BEFORE_FUNCTIONS`;
- prepends a helper invocation to the existing main body using `TranslationUnit.prependMainFunctionBody`;
- prints the AST and reparses the result to validate the one-main/helper-definition round trip.

The smoke test covers missing source, missing version, successful insertion with output/sampler/body preservation, extension and macro directive preservation, multiple main definitions, and helper-name collision. The probe is intentionally a no-op helper: it proves the AST insertion seam only. It does not adapt Flywheel's material, light, fog, cutout, OIT, sampler, or per-draw uniform semantics and is not connected to the runtime factory. The fragment gate remains fail-closed.

PR #95 CI run #815 completed successfully after the missing-version enum compile fix (commit `1c96d2fe032e429f361f2a17bad4117a4ac16874`). This confirms the build and registered smoke-test task only; it is not OpenGL driver, Iris/MakeUp, DH, Create, or in-game validation.


A separate architectural reference review is recorded in `COLORWHEEL_FLYWHEEL_IRIS_BRIDGE_REFERENCE.md`. It documents an existing AST-based composition model in Colorwheel: rename the shaderpack entry point, insert Flywheel callback wrappers and explicit data flow, preserve/map shaderpack outputs, and bind Iris runtime uniforms/samplers to a Flywheel-owned composed program. This is a design reference only; it is not copied into RenderCore and does not change the live gate.

The extension/macro preservation fixture was added after CI run #815, so that specific additional assertion is awaiting a new CI run. The previously reported #815 pass applies to the earlier revision only.
