## Purpose

Implementation workspace for key-aware mapping between Flywheel's `PipelineProgramKey` and RenderCore's Iris shader-instance roles.

## Intended implementation

- Resolve the role at the `CompilationHarness.get(K key)` / factory-provider boundary, where the complete key is still available.
- Distinguish default, embedded-light, crumbling, shadow, OIT, cutout, and debug variants without guessing from incomplete shader text.
- Define explicit support tiers and fail-closed behavior for unsupported combinations.
- Keep Iris pipeline/program references reload-safe and dimension-aware; do not retain stale pipeline objects across resource reload or dimension changes.
- Keep the initial candidate restricted to a narrow solid instancing path; reject crumbling/OIT/shadow/Sable until their separate contracts are covered.

## Acceptance criteria

- A table-driven key-to-role test matrix covers every known key dimension.
- Unknown or ambiguous keys reject rather than silently selecting a default shader.
- Shaderpack pipeline replacement invalidates cached role/program references.
- Role mapping does not change Flywheel's material-level runtime semantics.
- Tests verify the exact supported Flywheel target ABI boundary.

## Safety boundary

This PR does not enable rendering or claim MakeUp compatibility. It defines and tests program identity/routing only.

## Validation

No implementation or runtime claim is made by this initial plan commit.