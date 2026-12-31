## Purpose

Implementation workspace for key-aware mapping between Flywheel's `PipelineProgramKey` and RenderCore's Iris shader-instance roles.

## Intended implementation

- Resolve the role at the `CompilationHarness.get(K key)` / factory-provider boundary, where the complete key is still available.
- Distinguish default, embedded-light, crumbling, shadow, OIT, cutout, and debug variants without guessing from incomplete shader text.
- Restrict instance shader templates to the audited built-in `transformed.vert`, `posed.vert`, and `oriented.vert` paths; custom mod-provided instance templates must use stock Flywheel fallback until separately audited.
- Implement an immutable, Minecraft-independent snapshot classifier and a thin adapter from Flywheel's complete `PipelineProgramKey`.
- Define explicit support tiers and fail-closed behavior for unsupported combinations.
- Keep Iris pipeline/program references reload-safe and dimension-aware; do not retain stale pipeline objects across resource reload or dimension changes.
- Keep the initial candidate restricted to a narrow solid instancing path; reject crumbling/OIT/shadow/Sable until their separate contracts are covered.

## Acceptance criteria

- A table-driven key-to-role test matrix covers the default material identity, custom/missing material and light shader identities, all OIT modes, context roles, shadow, cutout, debug, and malformed metadata.
- Unknown or ambiguous keys reject rather than silently selecting a default shader.
- Shaderpack pipeline replacement invalidates cached role/program references.
- Role mapping does not change Flywheel's material-level runtime semantics.
- Tests verify the exact supported Flywheel target ABI boundary.

## Safety boundary

This PR wires the key policy into the live instancing harness factory. Only the exact default block key can reach Iris source resolution; embedded, crumbling, shadow, OIT, cutout, debug, and unknown keys fall back to stock Flywheel. The current fragment-stage gate still rejects all Flywheel fragment programs, so all present keys continue to use stock Flywheel until fragment composition is implemented. No backend is enabled and no MakeUp compatibility is claimed.

## Validation

CI and source-level tests cover key classification and fallback wiring. No in-game Mixin application, GL link, MakeUp, DH, or Create runtime validation is claimed.