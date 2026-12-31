# Flywheel pre-link binding application design

## Decision

Do not replay Flywheel's `preLink` callback against an Iris-owned `ShaderInstance`. The callback is a pre-link contract: OpenGL attribute and fragment-output bindings must be established before the native program is linked. Calling it after Iris has linked the program cannot repair locations and may target a program that is not current.

The existing `FlywheelPreLinkBindingRecorder` is the correct first boundary: execute the callback against a recorder, capture only declarative name/location pairs, and reject every operation outside that contract. It must remain disconnected from the live linker until the source transformation is proven.

## Safe application point

The only viable integration point in the current architecture is before Iris compiles/links the composed shader sources:

1. Capture the callback at the start of `IrisIntermediateProgramLinker.link`.
2. Pass the immutable bindings alongside the vertex/fragment source pair to the shader factory.
3. Apply vertex attribute locations to the final vertex translation unit and fragment output locations to the final fragment translation unit, after Flywheel source composition but before Iris' compile/link step.
4. Reparse and validate both transformed translation units. Reject the program if any active requested binding cannot be represented unambiguously.
5. Only then construct the Iris `ShaderInstance`.

This requires extending the factory input contract; it must not be implemented by calling `bindAttribLocation` or `bindFragDataLocation` on the returned `GlProgram`.

## AST transformation rules

The transformation must be declaration-aware, not regex replacement:

- Match only top-level vertex `in` declarations by exact identifier.
- Match only top-level fragment `out` declarations by exact identifier.
- Add `layout(location = N)` to a declaration only when it has no explicit location.
- If an explicit location already exists, accept only an exact match; otherwise reject.
- Reject missing declarations for bindings that are required by the composed stage. Do not silently drop a binding.
- Reject location collisions between distinct active declarations in the same stage, except where the GLSL interface explicitly permits a shared location (no such exception is assumed by this prototype).
- Preserve interpolation qualifiers, precision qualifiers, arrays, interface blocks, and preprocessor directives.
- Handle multiple declarators in one declaration only if the AST can assign and validate each identifier independently; otherwise fail closed.
- Do not infer a binding from a declaration's order.

## Output bindings and OIT

The seven Flywheel fragment output bindings include several alternative OIT outputs that are not necessarily declared simultaneously. The transformation must distinguish inactive/absent alternative outputs from an active required output. It must not synthesize missing output variables or assume all seven outputs coexist. The selected OIT pipeline/program mode must provide the expected active output set, or the factory must reject the source pair.

## Validation gates

Before wiring this into the live factory:

1. Add AST tests for absent declarations, matching and conflicting explicit locations, duplicate locations, arrays, multiple declarators, interface blocks, and preserved qualifiers/directives.
2. Feed the actual callback produced by the target Flywheel `PipelineCompiler` into the recorder; do not rely only on a hand-written copy of the expected bindings.
3. Compare the transformed declarations against the six Flywheel vertex attributes and each supported OIT output variant.
4. Verify the exact resolved `1.0.7-48` artifact's callback and declaration contract. The upstream `1.21.1/dev` source cross-check is not a substitute for this.
5. Keep the Iris/Flywheel runtime gate closed until OpenGL integration tests pass with shaderpacks and without shaderpacks.

## Current safety boundary

No runtime linker, shader factory, renderer gate, or default configuration is changed by this design note. The GL handle lease remains unrelated to the current Iris-owned program path and must not be wired into it.
