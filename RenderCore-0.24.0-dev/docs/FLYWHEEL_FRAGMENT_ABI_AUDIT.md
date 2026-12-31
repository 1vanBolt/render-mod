# Flywheel Fragment ABI Audit — Iris Instancing Bridge

## Scope and pinned source snapshots

This audit maps the fragment-stage contract that the Iris intermediate harness receives from Flywheel. It is intentionally an ABI/source audit, not an implementation claim.

- Flywheel source snapshot: `Engine-Room/Flywheel` commit `b6181168d8669210eb22ab094b000dae244da704` (the 1.21.1/dev snapshot previously used for the bridge).
- Iris source snapshot: `IrisShaders/Iris` commit `eb7afb99f747cc8ed5ee4072119539035d33cefd` (release-aligned 1.8.14 source snapshot).
- RenderCore integration under review: `IrisIntermediateProgramLinker`, `IrisIntermediateShaderInstanceFactory`, `IrisFlywheelShaderFactory`, `IrisProgramSourceAdapter`, and `IrisFlywheelFragmentStageGate`.

The exact published Flywheel 1.0.7-48 binary and the installed Iris JAR have not been bytecode-inspected here. This document makes source-snapshot claims only.

## 1. The Flywheel fragment is a complete pipeline stage

`PipelineCompiler.create(...)` builds a fragment translation unit in this order:

1. `internal/api_impl.frag`
2. the key's `MaterialShaders.fragmentSource()`
3. pipeline-supplied fragment components
4. the generated fog component
5. the key's `LightShader.source()`
6. either the selected cutout component or the OFF cutout implementation
7. the pipeline's fragment main resource

For the built-in instancing pipeline, the final resource is `internal/instancing/main.frag`. That resource includes `internal/common.frag` and `internal/instancing/light.glsl`, unpacks the packed material uniforms, then invokes `_flw_main()`.

Therefore, the fragment string received by RenderCore is not just a user material callback. It is Flywheel's assembled fragment program, including API declarations, the selected material callback, generated fog/cutout dispatch, lighting, and the final output path.

## 2. Fragment API and varying contract

The documented fragment API exposes these interpolated values:

| Symbol | Type | Meaning |
|---|---|---|
| `flw_vertexPos` | `vec4` | Vertex position passed to the fragment stage |
| `flw_vertexColor` | `vec4` | Vertex color |
| `flw_vertexTexCoord` | `vec2` | Diffuse texture coordinates |
| `flw_vertexOverlay` | `ivec2` | Overlay coordinates |
| `flw_vertexLight` | `vec2` | Lightmap coordinates |
| `flw_vertexNormal` | `vec3` | Vertex normal |
| `flw_distance` | `float` | Flywheel distance varying |

The API also exposes `FlwMaterial flw_material`, `flw_sampleColor`, mutable fragment color/overlay/light values, and the material/light/fog/cutout callback signatures:

- `void flw_materialFragment()`
- `void flw_shaderLight()`
- `vec4 flw_fogFilter(vec4 color)`
- `bool flw_discardPredicate(vec4 finalColor)`

Sampler declarations include `flw_diffuseTex`, `flw_overlayTex`, and `flw_lightTex`.

These are not interchangeable with Iris' shaderpack varyings or uniforms. The vertex adapter must export the complete subset actually consumed by the accepted fragment implementation, with matching types and interpolation qualifiers. The current vertex pipeline's validation remains necessary but does not solve fragment ownership.

## 3. What the default fragment actually does

The stock `material/default.frag` callback is empty. That does **not** make the assembled Flywheel fragment a no-op.

The shared `_flw_main()` path still:

1. samples `flw_diffuseTex` and multiplies it by vertex color;
2. initializes mutable overlay and light coordinates;
3. calls the material fragment callback;
4. optionally applies the crumbling texture path;
5. calls the selected light shader;
6. optionally evaluates the cutout predicate;
7. applies cardinal diffuse lighting according to `FlwMaterial`;
8. optionally applies the overlay texture;
9. optionally applies the lightmap texture;
10. optionally replaces the result with Flywheel debug visualization;
11. calls the selected fog filter;
12. writes either the normal color output or the selected OIT output.

The initial role-policy candidate uses the exact default material and default-off cutout, but its selected `smooth_when_embedded.glsl` light callback is still executable behavior: under `FLW_EMBEDDED`, it calls Flywheel's light query and can update light coordinates and ambient occlusion. The candidate must not be described as a pure texture passthrough.

## 4. Output and binding ABI

The stock instancing fragment main declares `uniform uvec2 _flw_packedMaterial`, unpacks fog/cutout indices and material properties, and calls the shared Flywheel main.

The shared fragment implementation has mutually exclusive output families:

- non-OIT: `out vec4 _flw_outputColor`;
- depth-range OIT: `out vec2 _flw_depthRange_out`;
- coefficient collection: `_flw_coeffs0..3`;
- OIT evaluation: `out vec4 _flw_accumulate`.

The compiler's pre-link callback binds the Flywheel output names to explicit fragment color locations (including location zero for normal color). It also binds the vertex attribute locations. Its post-link callback assigns the standard Flywheel diffuse, overlay, light, depth-range, coefficient, and blue-noise samplers, then invokes the pipeline's and context's link callbacks.

The instancing pipeline additionally binds these buffer samplers:

- `_flw_instances`
- `_flw_lightLut`
- `_flw_lightSections`

The draw manager uploads `_flw_packedMaterial` and `_flw_baseVertex` for normal draws, and `_flw_baseInstance` for crumbling draws. The instancing program is therefore coupled to draw-time uniforms, sampler bindings, and the exact output path; a fragment-only source splice cannot be considered complete without those dependencies.

## 5. Iris owns a different fragment contract

The current RenderCore `IrisProgramSourceAdapter` replaces the vertex source but deliberately retains the original shaderpack fragment source and the original `ProgramDirectives`.

In the pinned Iris source snapshot:

- `ProgramSource` stores the fragment source and parsed directives together; `withDirectiveOverride` can preserve the original directives on a derived source.
- `ShaderCreator.create(...)` runs Iris' `TransformPatcher.patchVanilla(...)` over the ProgramSource stages, then creates the Iris `ExtendedShader`.
- The resulting shader uses Iris' shaderpack sampler setup, custom uniforms, vanilla uniforms, G-buffer/shadow sampler registration, alpha test, blend override, and buffer blend overrides.
- Iris' directives include shaderpack output routing such as DRAWBUFFERS / RENDERTARGETS and blend/alpha behavior.

This means Iris' fragment stage is not a disposable placeholder. Replacing it with Flywheel's `main.frag` would discard shaderpack behavior and its output routing. Linking Flywheel's full fragment source beside the Iris fragment source is also invalid as a general strategy: both stages define an entry point and their output declarations/locations are independently owned.

## 6. Why the current fail-closed gate is correct

The current `IrisFlywheelFragmentStageGate` rejects every non-empty Flywheel fragment source. That is conservative, but correct: the current factory preprocesses and composes only the vertex stage, then creates an Iris shader with the original shaderpack fragment.

If the gate were weakened to accept the default material because its callback body is empty, the bridge would still silently omit Flywheel's diffuse sample, lighting, overlay/lightmap, fog, and final fragment behavior. That would be a visual correctness regression, not a partial implementation.

Do not open the gate or enable the backend on the basis of the default material identity alone.

## 7. Required architecture for a real fragment bridge

A future implementation must provide a source transformation with all of these properties:

1. **Single final entry point.** Preserve Iris' fragment entry point and output contract while introducing Flywheel material processing as a well-defined helper/phase. Do not concatenate two `main()` functions.
2. **Shaderpack-aware insertion.** Identify a safe insertion point in the parsed Iris fragment representation. A text append or first-match `main` rewrite is not sufficient. The transformation must preserve preprocessor branches and shaderpack directives.
3. **Explicit color/data flow.** Define exactly which Iris inputs seed Flywheel's material color, texture, overlay, light, normal, and position data, and how the Flywheel result feeds the shaderpack fragment. Do not assume the shaderpack uses vanilla color in a single predictable expression.
4. **Output ownership.** Keep Iris' G-buffer output declarations, DRAWBUFFERS/RENDERTARGETS, blend and alpha behavior authoritative. The initial tier must reject Flywheel OIT and any pass that requires Flywheel-owned multiple outputs.
5. **Uniform and sampler bridge.** Supply the packed material uniform, Flywheel material properties, diffuse/overlay/light samplers, and any active instance/light buffer samplers with collision-free texture units and correct per-draw update timing.
6. **Lighting and fog semantics.** Either reproduce the selected Flywheel light/fog callbacks exactly or reject keys whose semantics are not implemented. The default embedded-light callback is not equivalent to no lighting.
7. **No silent loss.** Unknown material callbacks, light callbacks, fog variants, cutout, debug, crumbling, OIT, shadow, custom instance types, or shaderpack stages must continue to fall back to stock Flywheel.
8. **Reload-safe lifecycle.** Shaderpack reload, world/dimension transitions, resource reload, and Flywheel cache invalidation must rebuild the composed source and its Iris shader instance without stale directives or program references.

## 8. Suggested support tiers

| Tier | Candidate | Status |
|---|---|---|
| 0 | Existing stock Flywheel fallback; Iris harness declines fragment composition | Implemented and safe |
| 1 | Default material, non-embedded, audited default light/fog, cutout OFF, OIT OFF, non-shadow, non-debug, no crumbling; Iris fragment helper insertion and output ownership proven | Not implemented |
| 2 | Custom material fragment/light/fog/cutout adapters with per-key semantics | Not implemented |
| 3 | Crumbling, OIT, shadow, Sable, custom pipeline and indirect paths | Not implemented |

Even Tier 1 requires proof of a real shaderpack-aware fragment insertion and OpenGL 3.3 compile/link. It is not enabled by this audit.

## 9. Validation still required

Before any capability predicate can advertise Tier 1:

- fixture tests for the exact assembled Flywheel fragment inputs and output variants;
- tests that reject multiple entry points, unknown outputs, unsupported sampler declarations, unsupported preprocessor layouts, and missing varying declarations;
- Iris preprocessing and TransformPatcher integration tests against the release-aligned source snapshot;
- OpenGL 3.3 compile/link tests with the target Iris 1.8.14 build;
- in-game tests with MakeUp, Create moving visuals, resource reload, world/dimension change, and fallback after a rejected key.

No MakeUp, DH, in-game, OpenGL-driver, FPS, or JAR validation is claimed by this document.


## 10. Recheck against the pinned Flywheel source tree

A direct source recheck was performed against the audit's pinned Flywheel commit `b6181168d8669210eb22ab094b000dae244da704` (not merely the newer upstream search result). The following files were fetched from that exact ref and agree with the stage model above:

- `docs/flywheel/api/stage/fragment.glsl`
- `common/src/backend/resources/assets/flywheel/flywheel/internal/common.frag`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java`
- `common/src/lib/resources/assets/flywheel/flywheel/light/flat.glsl`
- `common/src/lib/resources/assets/flywheel/flywheel/fog/none.glsl`

This confirms several concrete constraints for any Tier 1 candidate:

1. The pipeline compiler selects the fragment material source, generated fog component, selected `LightShader.source()`, and either generated cutout dispatch or the OFF implementation before appending the pipeline fragment main. These are independent key dimensions; a role name alone does not establish a safe fragment subset.
2. The shared main always initializes sampled diffuse color and mutable fragment light/overlay values, calls the material callback, calls the selected light callback, applies cardinal diffuse lighting, optionally samples overlay/lightmap, then runs the fog callback before output. A default material callback being empty does not bypass this work.
3. The default `fog/none.glsl` callback is a genuine identity function, and the default cutout OFF dispatch is generated as `false`; those can be classified as identity/no-discard only when the actual key/source proves they are selected.
4. The flat light callback still performs `flw_lightFetch` and may raise fragment light coordinates. The smooth callback additionally applies ambient occlusion to fragment color when the material requests it. Neither may be silently dropped. A Tier 1 implementation must either bind/execute the exact selected light behavior or reject that key.
5. The fragment compiler emits normal color or one of several OIT output families and has explicit pre-link fragment-output bindings. Iris must remain the sole owner of shaderpack G-buffer outputs; the initial adapter must reject every OIT key rather than trying to transplant Flywheel output declarations.

The AST helper prototype does not yet satisfy any of these semantic requirements. It remains a structural parser/insertion test only, and the runtime fragment gate remains fail-closed.
