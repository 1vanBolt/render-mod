# Iris/Flywheel post-material shaderpack state restoration

## Problem

The Iris shaderpack program is applied before Flywheel material setup. Flywheel's material path can then bind its diffuse texture on T0 and mutate texture filtering. Iris' sampler allocation and its shaderpack texture bindings therefore cannot be assumed to remain intact until the draw.

Reserving a new texture unit alone does not solve this: Flywheel's material setup and sampler assignment must be redirected as a coordinated change. This follow-up adds an explicit ordering seam without pretending that the GL restoration itself is implemented.

## Submission order

The extended `IrisFlywheelDrawSubmission.submit(..., shaderpackStateRestore, ...)` overload enforces:

1. Iris-owned program bind.
2. Environment setup.
3. Flywheel material setup.
4. Caller-provided restoration of Iris-owned shaderpack texture state.
5. Flywheel instance sampler setup.
6. Geometry draw.
7. Iris wrapper cleanup in `finally`.

The restoration callback runs even when material setup throws after partially mutating state. If restoration also throws, its exception is attached as suppressed to the original material exception unless both callbacks throw the same exception object, in which case self-suppression is skipped so the primary failure remains intact. The same primary-exception preservation applies to final Iris wrapper cleanup: a cleanup failure is suppressed when another failure is already in flight, and is propagated normally when it is the only failure.

## Required callback contract

The eventual DrawManager adapter must snapshot and restore every Iris-owned state item that Flywheel material setup can affect for the active pass, including:
- texture object bindings for the shaderpack's active texture units and targets;
- sampler-object bindings and shaderpack sampler assignments where applicable;
- texture filtering/wrap parameters if the material path mutates shared texture objects;
- any other Iris-owned per-draw texture state discovered in the exact runtime call path.

The callback must restore the active program's expected state, not merely bind a guessed texture to T0. It must not restore unrelated framebuffer, viewport, blend, or depth state unless a separate audited owner contract requires it.

## Compatibility and limitations

- The existing overload remains source-compatible for callers that do not mutate Iris-owned texture state.
- Shaderpack-aware callers must use the overload with an explicit restoration callback.
- No OpenGL calls or state snapshots are implemented here.
- No T0/T1/T2 redirection, new sampler unit, shader uniform rewrite, fragment gate activation, backend registration, or DrawManager activation is included.
- A runtime adapter must be built against the exact Flywheel and Iris target artifacts and tested on OpenGL before it can advertise the capability as ready.

## Validation

Smoke tests verify callback ordering, restoration after a partially failing material setup, suppression of a secondary restore exception, and final Iris wrapper cleanup. These are control-flow tests, not proof of correct driver state restoration.
