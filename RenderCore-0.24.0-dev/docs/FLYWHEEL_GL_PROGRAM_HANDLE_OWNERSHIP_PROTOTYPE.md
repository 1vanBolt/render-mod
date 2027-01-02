# Flywheel GL program handle ownership prototype

## Status

This is an isolated lifecycle primitive. It is not connected to Flywheel's linker, program cache, instancing backend, or Iris pipeline. It does not activate any rendering path.

## Intended ownership boundary

A future Flywheel-owned Iris-aware program may wrap the handle returned by Flywheel's stock ProgramLinker only after the integration proves all of the following against the exact target Flywheel 1.0.7-48 runtime:

1. The stock linker has completed its pre-link callback, link, and validation before the Iris-aware wrapper is constructed.
2. The source GlProgram wrapper is not retained by any cache/compiler/cleanup path that can later call delete().
3. The source wrapper is abandoned without native deletion, and the Iris-aware wrapper becomes the sole native-handle owner.
4. Every reload, cache invalidation, failed post-link initialization, and shutdown path releases the adopted handle exactly once.
5. A failed Iris builder setup cannot leak the newly linked handle or leave a partially initialized wrapper reachable from Flywheel's cache.

The current prototype's FlywheelGlProgramHandleLease covers only the final local lease semantics: positive handle validation, access while open, idempotent close, and at-most-once deletion callback invocation. It cannot prove or enforce item 2; that is an integration precondition, not something a helper can solve after the fact.

## Failure semantics

The lease marks itself closed before invoking the deletion callback. If native deletion throws, it does not retry: the caller has relinquished ownership and a second deletion attempt could target a reused GL name. The failure must be logged/handled by the eventual owner.

## Required next investigation

Inspect the exact published Flywheel 1.0.7-48 bytecode and trace the full ProgramLinker -> compiler/cache -> GlProgram.delete() path. Record every retained wrapper reference and teardown call site. If the stock path cannot safely abandon the source wrapper, implement a dedicated linker that constructs the Iris-aware subclass before link while preserving Flywheel's pre-link callback and failure cleanup.

## Validation boundary

FlywheelGlProgramHandleLeaseSmokeTest is a dependency-light Java lifecycle test wired into Gradle check. Passing it proves only the lease's local state semantics. It does not prove GL deletion behavior on a driver, Iris uniform/sampler/image setup, fragment composition, MakeUp compatibility, or in-game rendering.
