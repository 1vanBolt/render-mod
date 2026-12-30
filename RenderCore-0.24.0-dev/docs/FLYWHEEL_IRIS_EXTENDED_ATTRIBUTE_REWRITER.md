# Flywheel / Iris extended vertex attribute AST rewrite

## Scope

`FlywheelVertexExtendedAttributeRewriter` adds an AST pass for the four Iris extended terrain attributes consumed by Flywheel's extended vertex input template:

- `at_tangent` → `_flw_at_tangent`
- `at_midBlock` → `_flw_at_midBlock`
- `mc_midTexCoord` → `_flw_mc_midTexCoord`
- `mc_Entity` → padded `_flw_v_mc_Entity`

The pass removes the original shaderpack input declarations, records their vector dimensions, and rewrites references through the GLSL AST. Existing explicit swizzles such as `at_tangent.xyz` are preserved; unqualified references are narrowed to the declaration's original dimension. `mc_Entity` is padded to the original shaderpack vector width.

The implementation follows the corresponding mapping behavior in Iris Flywheel Compat revision `d7a7ee55341910c8fef60aa54ed1c0e3f5e1a162`; the MIT notice is included in `THIRD_PARTY_NOTICES.md`.

## Preconditions and limits

- Source must already have passed Iris/JCPP preprocessing.
- Extended attributes must be scalar/vector declarations; matrix and duplicate declarations fail closed.
- The pass assumes a compatible Flywheel extended vertex template has supplied the `_flw_*` symbols.
- It does not itself inject those symbols or the Flywheel template main body.
- It does not rewrite `gl_MultiTexCoord1`, `ftransform()`, texture matrices, shaderpack-specific light LUT, Sable/Veil compatibility, or normal/UV mutation propagation inside Flywheel's helper functions.
- This pass is not yet wired into `IrisProgramSourceAdapter` or the shader factory. Backend activation remains disabled.

## Validation

`FlywheelVertexExtendedAttributeRewriterSmokeTest` verifies declaration removal, preservation of existing swizzles, vector-dimension mapping, `mc_Entity` padding, matrix/duplicate rejection, and fail-closed behavior for missing GLSL version. The test is wired into Gradle `check`.
