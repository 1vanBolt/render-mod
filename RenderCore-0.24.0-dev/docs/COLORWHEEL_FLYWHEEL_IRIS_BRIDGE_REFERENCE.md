# Colorwheel as a Flywheel/Iris Fragment-Bridge Reference

## Why this reference matters

A source-level review of `djefrey/Colorwheel` at commit
`ce88ac683cd21cff856f7e5b49abd1161aca7f63` found an existing architecture that
solves the same broad integration problem: execute Flywheel material/light/cutout
semantics inside an Iris shaderpack program while retaining shaderpack logic.

This is an architectural reference, not a dependency recommendation and not proof
that RenderCore can reuse the implementation unchanged. The pinned Colorwheel
`gradle.properties` identifies Minecraft 1.20.1, Iris 1.7.6, and Flywheel 1.0.6-278.
RenderCore targets Minecraft 1.21.1 with Iris 1.8.14 beta.1 and Flywheel 1.0.7-48,
so treat every API, source ABI, and runtime detail as version-specific until re-audited.
The source targets its own program pipeline, uniforms, sampler layout, and shaderpack
contracts. No Colorwheel code is copied into RenderCore by this audit.

## 1. The central composition direction

Colorwheel does not simply replace the shaderpack fragment with Flywheel's complete
`common.frag`, nor does it append Flywheel's `main()` to the pack source.

Its program compiler assembles a Flywheel-owned fragment program from:

1. Flywheel API declarations;
2. the selected cutout implementation;
3. the material fragment source;
4. the selected fog and light sources;
5. `iris_compat.frag`, which exposes the Flywheel fragment callback bridge;
6. the transformed Iris shaderpack fragment as a source component;
7. the pipeline's fragment wrapper and post-fragment/OIT component.

The shaderpack fragment is therefore treated as a participant in a larger composed
program. The patcher renames the shaderpack `main` to `_clrwl_shader_main` so a single
wrapper entry point can control execution order. This avoids a second `main` and
allows Flywheel's material/light/cutout phase to run from the shaderpack's own
fragment flow.

This is the most important design finding: a working bridge needs an explicit
composition contract and a single owner for the final entry point. Merely adding a
helper to the existing Iris `main` is not sufficient unless the shaderpack is also
transformed to call that helper with correct source data and output semantics.

## 2. Callback interception and data flow

`iris_compat.frag` defines wrappers around the Flywheel callbacks:

- a material wrapper calls `flw_materialFragment()` and handles overlay extraction;
- a light wrapper calls `flw_shaderLight()` and conditionally applies legacy diffuse lighting;
- a compute function initializes Flywheel fragment inputs, executes material and
  light callbacks, computes AO, runs cutout/discard, and returns color/light/overlay
  values to the shaderpack.

`ClrwlTransformPatcher` then rewrites references to those callbacks so the
assembled Flywheel main calls the wrapper functions. It also maps shaderpack-side
legacy inputs and matrices to Flywheel-provided values, including vertex position,
normal, color, texture coordinates, light coordinates, and overlay.

This makes the bridge's data contract explicit: the shaderpack must supply or
consume a well-defined set of values. The callback wrapper is not a magic way to
infer arbitrary shaderpack semantics.

## 3. Shaderpack outputs remain a separate compatibility problem

The patcher handles fragment outputs structurally:

- recognizes explicit `layout(location = N) out vec4` declarations;
- recognizes legacy `gl_FragColor` and literal-index `gl_FragData[N]` uses;
- records output-index/name mappings;
- can replace or normalize declarations when custom outputs are requested.

The compiler also creates OIT-specific output/sampler components and post-fragment
logic from the shaderpack's directives. This is a substantial subsystem, not a
small extension to the current AST probe.

RenderCore must not assume Iris' G-buffer layout is equivalent to Flywheel's
`_flw_outputColor` or OIT output families. Any first implementation should
preserve Iris' selected output contract and reject unsupported OIT/shadow passes
until their output routing is deliberately implemented.

## 4. Iris integration points used by the reference

The reference `ClrwlProgram.postLink()` creates Iris `ProgramUniforms`,
`CustomUniforms`, `ProgramSamplers`, and `ProgramImages` for the custom
Flywheel program. It adds Flywheel samplers as external samplers, then asks the
Iris rendering pipeline to add G-buffer or shadow samplers and images. At draw
time it updates Iris samplers/uniforms/custom uniforms/images and uploads
Flywheel-specific per-draw material/instance uniforms.

This confirms that a custom composed Flywheel program can participate in Iris'
uniform and sampler ecosystem without being an ordinary Iris `ShaderInstance`.
It does **not** prove that RenderCore's current `IrisShaderInstanceFactory` path
can support the same arrangement. The program ownership/lifecycle model is
different and needs an explicit design decision.

## 5. What RenderCore can reuse conceptually

The following concepts are worth carrying into a RenderCore design:

1. **One final `main()`**: rename the pack entry point and provide one wrapper
   entry point after all semantic stages are assembled.
2. **AST-based callback routing**: replace references to known Flywheel callbacks
   with adapter hooks structurally, rather than doing textual concatenation.
3. **Explicit shaderpack-to-Flywheel inputs**: define exact mappings for position,
   normal, tint, texture coordinates, overlay, light, and matrices.
4. **Iris-owned runtime data**: source Iris custom uniforms, G-buffer/shadow
   samplers, and image bindings from the active pipeline at the correct update
   phase.
5. **Explicit output map**: parse/validate shaderpack outputs and directives before
   accepting a program key.
6. **Per-key capability checks**: material, light, fog, cutout, context, debug,
   transparency/OIT, shadow, and crumbling are distinct dimensions; unknown
   combinations must decline safely.

## 6. What must not be inferred

- This reference is not proof of compatibility with the user's exact Iris 1.8.14
  beta.1 binary or MakeUp shaderpack.
- It does not show that arbitrary shaderpacks can be transformed safely.
- It does not mean all shaderpack stages or all G-buffer programs share one
  fragment ABI.
- It does not establish a safe Tier 1 subset for RenderCore without fixtures and
  OpenGL 3.3 compile/link tests.
- It does not justify opening `IrisFlywheelFragmentStageGate` or enabling the
  backend.
- It does not cover RenderCore's Distant Horizons, Sable, or Veil interactions.

## 7. Recommended RenderCore architecture fork

Before implementing more AST mutations, decide between two materially different
models:

### A. Keep Iris as final program owner

Transform the shaderpack fragment so its own entry point calls a RenderCore
Flywheel helper with explicitly reconstructed inputs and receives the processed
result. This keeps Iris' normal `ShaderInstance` path but requires robust
per-program patching and output-safe insertion. The current AST probe is only a
small primitive for this model.

### B. Build a Flywheel-owned composed program integrated with Iris runtime data

Use a Flywheel compilation harness for the complete composed stages, inject the
transformed Iris shaderpack source as a component, and bridge Iris directives,
uniforms, custom uniforms, samplers, images, and output maps into the custom
program lifecycle. This is closer to the Colorwheel reference and likely offers a
clearer single-entry-point contract, but it is a much larger renderer/backend
integration and cannot be represented as a simple `ShaderInstance` replacement.

Do not mix the two models halfway. In particular, do not compile a Flywheel-owned
fragment into an Iris-owned `ShaderInstance` while leaving both systems' output,
sampler, and program lifecycle assumptions implicit.

## Source files reviewed

- `common/src/main/java/dev/djefrey/colorwheel/compile/ClrwlPrograms.java`
- `common/src/main/java/dev/djefrey/colorwheel/compile/ClrwlProgram.java`
- `common/src/main/java/dev/djefrey/colorwheel/compile/transform/ClrwlTransformPatcher.java`
- `common/src/main/resources/assets/colorwheel/flywheel/internal/iris_compat.frag`
- `common/src/main/resources/assets/colorwheel/flywheel/internal/iris_compat.vert`
- `common/src/main/java/dev/djefrey/colorwheel/compile/component/IrisShaderComponent.java`

All observations above are source-level findings at the pinned Colorwheel commit.
No Colorwheel runtime was executed, no binary was inspected, and no RenderCore
implementation or runtime gate was changed by this audit.
