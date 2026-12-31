## Purpose

Implementation workspace for connecting RenderCore's existing Iris intermediate compilation harness to Flywheel's real instancing shader reload path.

## Intended implementation

- Target the `PipelineCompiler.create(...)` call to `Compile.ProgramStitcher.harness(marker, sources)`.
- Replace the returned harness only for the exact `instancing` marker and the supported Flywheel/Iris ABI.
- Leave `indirect` on Flywheel's original harness.
- Avoid mutating Flywheel's private final harness field after construction.
- Preserve resource reload, cache invalidation, and reusable `deleteAll()` semantics fixed in PR #87.
- Guard Mixin application through the existing optional-mod/version compatibility boundary.
- Keep all optional Flywheel types isolated from RenderCore's normal startup path.

## Acceptance criteria

- No Flywheel classes load when Flywheel is absent.
- No Mixin target is applied to an unknown Flywheel version or changed method shape.
- Instancing harness factory receives the correct marker and resource source.
- Indirect harness remains unchanged.
- Harness reuse after material fog/cutout source expansion remains valid.
- Automated source/fixture tests cover marker routing and unsupported ABI fail-closed behavior.

## Safety boundary

This PR does not activate a new backend or change backend selection. It only wires the compilation seam. Shaderpack capability remains false until the later eligibility and Engine/DrawManager work is complete.

## Validation

No implementation or runtime claim is made by this initial plan commit.