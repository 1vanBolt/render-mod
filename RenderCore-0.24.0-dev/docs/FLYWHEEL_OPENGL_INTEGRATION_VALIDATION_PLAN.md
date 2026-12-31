## Purpose

Implementation workspace for automated and in-game validation of the first Flywheel/Iris instancing tier on the project's primary OpenGL path.

## Validation matrix

- Flywheel absent / present; registration probe disabled / enabled.
- Iris absent / present; shaderpack off / on.
- MakeUp shaderpack as a target test, without assuming compatibility in advance.
- Create static and moving visuals, block entities, entities, light updates, and render-origin changes.
- Resource reload, world unload, dimension switch, shaderpack reload, and backend registry freeze.
- Unsupported crumbling, OIT, shadow, Sable, and unknown material roles.
- Backend fallback and explicit `flywheel:off` behavior.
- OpenGL 3.3 shader compile/link, framebuffer state, blend/depth/write-mask restoration, sampler reservations, and resource lifetime.

## Test tiers

### Automated / source-level

- Verify that the exact Flywheel `PipelineCompiler.create(...)` call site is the only harness replacement point.
- Assert marker routing: `instancing` may select the Iris adapter; `indirect` must retain the original harness.
- Exercise the reusable harness lifecycle: compile, `delete()`, compile again.
- Exercise the key policy for DEFAULT, EMBEDDED, CRUMBLING, shadow, all non-OFF OIT, cutout, debug, null, and unknown values.
- Keep fragment composition and backend capability fail-closed until a real shader program is returned and validated.
- Run the full Gradle `check`, not only the isolated smoke-test task.

### In-game / target modpack

- Use the same fixed scene, camera path, render distance, simulation distance, shader settings, and DH settings for every comparison.
- Capture OpenGL vendor/renderer/version, RenderCore and mod versions, shaderpack name/version, and active Flywheel backend.
- Record average FPS, 1% low, frame-time p50/p95/p99/max, render-thread stall count/duration, and missing-visual count.
- Test resource reload, world unload, dimension change, shaderpack toggle/reload, and backend fallback before any performance comparison.
- Treat MakeUp + DH + Create moving contraptions as a required compatibility target, not as a presumed pass.

## Backend selection invariants

- With shaderpacks inactive, RenderCore must not replace Flywheel's normal instancing or indirect compilation path.
- With shaderpacks active, stock Flywheel GPU backend predicates are known to reject; RenderCore must still remain unsupported until every pass the delegated Engine can issue is covered.
- Explicit `flywheel:off` remains respected; a RenderCore candidate must not win merely because Iris is loaded.
- A failed Iris shader resolution or stale pipeline generation must reject the candidate and must never be cached as a successful program.
- Unsupported program keys must produce a reasoned rejection, not a fallback to the ordinary block role.

## Acceptance criteria

- No regression when RenderCore or Flywheel is absent.
- No missing Create visuals or silent draw drops.
- No GL errors or stale resource references through reload/unload.
- Unsupported passes fail closed with actionable diagnostics.
- Performance measurements include average FPS, 1% low, frame-time spikes, and render-thread stalls; compare the same scene and settings.
- Results distinguish source-level/automated CI validation from actual in-game validation.

## Safety boundary

Do not claim compatibility based on compilation alone. Do not ship a JAR or enable the backend by default until the target modpack's OpenGL + Iris + MakeUp + DH checks pass.

## Validation

No implementation or runtime claim is made by this initial plan commit.