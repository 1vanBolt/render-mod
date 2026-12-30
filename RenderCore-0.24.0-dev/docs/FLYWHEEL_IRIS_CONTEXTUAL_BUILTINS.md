# Context-aware Flywheel legacy vertex built-ins

## Scope

`FlywheelVertexBuiltinRewriter.rewriteFlywheelBuiltins` adds the contextual legacy-input rewrites used by Iris Flywheel Compat:

- `gl_Vertex` → Flywheel's per-instance clip-space reconstruction.
- `gl_MultiTexCoord0` → `flw_vertexTexCoord`.
- `gl_Normal` → `flw_vertexNormal`.
- `gl_Color` → `flw_vertexColor`, with the `_flw_ao` multiplier only when the light-LUT path is active and the program is not a shadow pass.
- `gl_MultiTexCoord1` → Flywheel light UV only outside the shadow pass.
- `ftransform()` → `flw_viewProjection * flw_vertexPos`.

All replacements are AST-based. The existing baseline `standardMappings()` API remains available for context-free use.

The mapping behavior follows Iris Flywheel Compat revision `d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162`; the project MIT notice is retained.

## Preconditions and limits

- Input must already be Iris/JCPP-preprocessed and contain a GLSL `#version` directive.
- The Flywheel template must provide all referenced `flw_*` symbols.
- Caller must supply the correct shadow and light-LUT context.
- This pass does not inject the template, rewrite texture matrices, handle extended attributes, propagate tangent/UV mutations, or compile/link the shader.
- It is not wired into the shader factory and does not activate a backend.

## Validation

`FlywheelVertexContextualBuiltinRewriterSmokeTest` verifies world vs shadow behavior, light-LUT color modulation, light UV mapping, and `ftransform()` rewriting. Gradle `check` runs the test.
