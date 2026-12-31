# Celeritas Flywheel/Iris Lifecycle Audit

## Scope and source identity

Reference repository: `GTNewHorizons/Celeritas`  
Inspected source commit: `9817bae4a5c14418ab7cc502727f697fa2512534`  
Relevant source root: `modern/src/main/flywheel_java/net/irisshaders/iris/compat/flywheel/`

This is a closer architectural reference than the older Colorwheel snapshot because the inspected Celeritas branch targets Minecraft 1.21.1. It is still **not an exact dependency match**: its `gradle.properties` pins Flywheel 1.0.6, while RenderCore targets Flywheel 1.0.7-48 and Iris 1.8.14 beta.1. Treat class names and call sequences as source-level design evidence, not binary/API compatibility proof. No Celeritas code is copied into RenderCore.

## Main finding: Celeritas owns a Flywheel GL program, then attaches Iris runtime state

Celeritas' `ClrwlProgram` extends Flywheel's `GlProgram`; it does not merely create an Iris `ShaderInstance` and substitute a fragment string.

Its post-link phase receives the active `IrisRenderingPipeline` and constructs the Iris runtime objects for the newly linked Flywheel program:

- `ProgramUniforms` and Iris `CommonUniforms`;
- `CustomUniforms`, assigned to the uniform builder and mapped to the program;
- `ProgramSamplers`, including explicit external Flywheel samplers;
- `ProgramImages`;
- Iris G-buffer or shadow samplers/images through `IrisRenderingPipeline.addGbufferOrShadowSamplers(...)`;
- Flywheel/bridge uniform-block bindings.

At bind time, the program binds its GL handle and updates samplers, standard uniforms, custom uniforms, and images. This is the critical lifecycle bridge: Iris' runtime shaderpack state is deliberately attached to a separately linked Flywheel-owned GL program.

The draw manager then updates Flywheel-specific per-draw uniforms and material state while that program is active. The architecture therefore has two cooperating owners: Flywheel/bridge code owns the linked program and draw semantics; Iris supplies shaderpack-aware runtime uniforms, samplers, images, and pipeline state.

## Program composition is a complete stage pipeline, not a fragment append

Celeritas' `ClrwlPrograms.createPipeline(...)` builds independent vertex, optional geometry, and fragment compilation pipelines.

The vertex composition includes Flywheel API declarations, instance struct, instance/material vertex sources, vertex layout, Iris compatibility code, a pipeline assembler, transformed Iris vertex source, and the selected pipeline vertex component.

The fragment composition includes Flywheel API implementation, selected cutout source, material fragment source, fog source, light source, Iris compatibility fragment source, OIT in/out declarations when required, transformed Iris shaderpack fragment source, the selected pipeline fragment component, and a final post-shader fragment component.

The shaderpack fragment is therefore one component inside a Flywheel-owned assembled program. It is not treated as a complete replacement for Flywheel's fragment stage, nor is the Flywheel fragment main appended to an untouched Iris main.

The key space also matters: material, light, fog, cutout, context, transparency/program group, debug mode, shadow state, and OIT mode all affect the generated program. A bridge that maps only a coarse shader role or only the material callback is incomplete.

## Shaderpack transformation and cache identity

Celeritas' `ClrwlProgramSources` caches patched shaderpack sources by a key containing the real shaderpack program identity, whether the program is crumbling, and whether custom outputs are needed. It obtains the shaderpack `ProgramSource`, preserves per-stage extension metadata and draw-buffer declarations, and transforms vertex, optional geometry, and fragment source separately.

The source transformer is therefore part of a larger contract: shaderpack program identity, output routing, draw-buffer metadata, crumbling behavior, and custom OIT output modes must remain aligned with the generated Flywheel program. A generic AST helper insertion does not provide that contract.

## Draw-time responsibilities and pass coverage

The instanced draw manager has distinct paths for solid, translucent, OIT, and crumbling work. It binds pass-specific Iris/Flywheel uniform buffers, light/overlay resources, instance buffers, and the appropriate framebuffer; selects programs using a material/context/pass key; updates common and per-instance uniforms; applies material render state; and submits the draw.

OIT is not a flag on the ordinary fragment shader: it has dedicated depth-range, coefficient-generation, evaluation, and composite phases with associated outputs, samplers, and framebuffers. Crumbling has its own program identity and texture/state handling. Shadow rendering selects a different program group and uniform path.

The manager also caches resources per `IrisRenderingPipeline`, removes stale pipeline data when the active pipeline changes, and deletes programs/framebuffers during reload or engine teardown. Any RenderCore implementation must account for those lifetimes rather than caching shaderpack-dependent state globally.

## Sampler reservation: useful model, but do not copy its fixed reservation policy

Celeritas reserves a fixed set of texture units for diffuse, overlay, light, crumbling, instance, light-LUT, light-section, and OIT resources, then registers corresponding external sampler uniforms with Iris. This makes its ownership contract explicit, but it can consume units even when a generated program optimizes a sampler away.

RenderCore's existing active-uniform inspection is more selective: reserve the instance buffer unit when `_flw_instances` is active, and reserve light LUT/section units only when their sampler-buffer uniforms are active. Preserve that dynamic policy unless target-version testing demonstrates a concrete reason to change it. Iris must not allocate a conflicting unit to a different active sampler type.

## Consequences for RenderCore

1. The current RenderCore path creates an Iris-owned `ShaderInstance` through its shader factory and intentionally rejects non-empty Flywheel fragments. That fail-closed behavior remains correct.
2. Celeritas demonstrates a viable *different ownership model*: a Flywheel-owned `GlProgram` with Iris runtime uniform/sampler/image integration. It is not evidence that the current `ShaderInstance` factory can safely accept a composed Flywheel program.
3. Do not mix the two models halfway. Either preserve Iris as final program owner and define a complete, shaderpack-aware Flywheel data contract inside Iris' main, or build a separately owned Flywheel GL program and explicitly integrate the target Iris pipeline's runtime objects and lifecycle.
4. The Celeritas route is substantially larger than the isolated AST prototype. Before implementation, RenderCore must inspect the exact target Iris 1.8.14 beta.1 and Flywheel 1.0.7-48 APIs for program construction, uniforms, samplers, images, framebuffer ownership, and reload lifecycle.
5. Keep OIT, crumbling, shadow, Sable, indirect, and custom pipeline paths fail-closed until each is independently covered. A default solid pass working is not full backend compatibility.
6. No backend capability predicate or fragment gate should be relaxed based on this audit alone.

## Verification limits

- This is a source review of the pinned Celeritas repository commit, not bytecode inspection of its published artifacts.
- Celeritas' Flywheel version differs from RenderCore's target.
- No exact target Iris/Flywheel binary inspection, OpenGL compile/link, MakeUp, Distant Horizons, Create, FPS, or in-game validation is claimed.
- This document changes no runtime behavior and activates no renderer.

## Backend registration, extra render passes, and failure recovery

Celeritas registers separate instancing and indirect backends with explicit priorities and capability predicates. Those predicates check the required GL feature support and whether the active shaderpack exposes compatible Flywheel program metadata. The compatibility check also rejects a shaderpack previously marked failed until the pack is reloaded; fallback mode is separately controlled by Iris configuration. This is a useful fail-closed pattern: compatibility is tied to the active pack, not merely to Iris being loaded.

The custom engine captures the active shaderpack and dimension when created, builds its program set and draw manager, and owns Flywheel light/environment storage. Its frame plan combines draw-manager and light-storage preparation and uses a frame flag so the shared preparation runs once even though the engine can render in several passes.

Flywheel's normal engine dispatch does not by itself cover every Iris pass. Celeritas subscribes to Iris shader render-pass events and dispatches additional translucent and shadow contexts through Flywheel's render dispatcher after entities. During rendering, the engine distinguishes shadow-solid, shadow-translucent, ordinary solid, and translucent contexts, and wraps GL work in a state-restoration guard. Exceptions trigger backend fallback; a pack that fails can be disabled for the current shaderpack instance so repeated renderer reloads do not loop through the same failure.

These are not optional polish details for a future RenderCore backend. Pass dispatch, frame-plan synchronization, GL state restoration, and pack-scoped failure recovery belong in the compatibility design alongside shader composition.
