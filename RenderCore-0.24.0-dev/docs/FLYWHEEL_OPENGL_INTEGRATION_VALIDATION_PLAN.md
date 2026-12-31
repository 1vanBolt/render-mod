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