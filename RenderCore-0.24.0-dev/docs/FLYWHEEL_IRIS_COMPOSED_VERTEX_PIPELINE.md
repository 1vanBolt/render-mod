# Composed Flywheel / Iris vertex source pipeline

## Purpose

The earlier adapter pieces are independently testable, but a caller must apply them in a strict order. `FlywheelIrisVertexSourcePipeline` provides one fail-closed entry point so callers cannot accidentally skip the extended-attribute rewrite or apply the template merge before Flywheel mutation propagation.

## Ordered stages

Given an Iris shaderpack vertex stage and the matching preprocessed Flywheel vertex template:

1. **Extended terrain attributes** — remove Iris declarations for `at_tangent`, `at_midBlock`, `mc_Entity`, and `mc_midTexCoord`; redirect references to Flywheel's extended vertex inputs; preserve the original declared dimensions in the result.
2. **Legacy built-ins** — rewrite `gl_Vertex`, `gl_MultiTexCoord0`, `gl_Normal`, `gl_Color`, and context-dependent `gl_MultiTexCoord1` / `ftransform()`. Shadow programs preserve `gl_MultiTexCoord1` and do not receive the light-LUT AO color multiplier.
3. **Flywheel mutation propagation** — mirror read-modify-write updates to `v.normal` and `v.texCoords` into `_flw_at_tangent.xyz` and `_flw_mc_midTexCoord.xy` in the Flywheel template.
4. **AST template merge** — inject Flywheel declarations and prepend its main-body statements into the adapted Iris main function.
5. **Final preflight** — require a version directive, one unambiguous main definition, and a `gl_Position` token.

If any stage fails, `compose` throws and returns no partially adapted source. Extended attributes mixed into one GLSL declaration with unrelated variables are rejected rather than deleting the unrelated declarations with the same AST node.

## Preconditions

- Both inputs must already be preprocessed by the active Iris/JCPP path.
- The Flywheel template must correspond to the same program role and extended vertex contract.
- Caller must supply the actual shadow-pass and light-LUT state.
- The Flywheel template must provide all `flw_*` symbols referenced by the mapped shaderpack source.
- This is source composition only; it is not a GLSL semantic validator.

## Explicit non-goals

This class does not run Iris/JCPP preprocessing, build an Iris `ProgramSource`, create a `ShaderInstance`, compile/link GLSL, bind uniforms or GL state, adapt geometry/shadow/OIT framebuffer state, register a Flywheel backend, or connect to the live Flywheel compilation/draw lifecycle. `IrisFlywheelShaderFactory.createFromPreprocessedSources` now exposes this composition as an explicit factory entry point and delegates final shader creation to Iris after validating the shadow-pass identity. The caller must still supply already-preprocessed source and the actual light-LUT state. This does not connect the factory to Flywheel's live program acquisition/draw lifecycle; backend activation remains disabled.

The byte-level Iris TERRAIN → Flywheel EXT_LAYOUT repacker is also a separate mesh-ingestion concern; composing GLSL does not convert vertex buffers or install an extended `VertexView`.

## Validation

`FlywheelIrisVertexSourcePipelineSmokeTest` composes a synthetic world shader and shadow shader, checking extended attributes, legacy built-ins, light-LUT context, normal/UV mutation mirroring, template insertion, final preflight, and fail-closed behavior. All component and composition smoke tests run under Gradle `check`.
