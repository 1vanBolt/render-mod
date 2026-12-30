# Iris/Flywheel vertex interface and transform-order audit

## Status

Audit/design only. No shader path is activated and no source transformation is changed here. The Iris/Flywheel fragment gate remains fail-closed.

Targets:
- Flywheel 1.0.7-48 source commit dbc2c6318e7626298948e6d75734350a2cd99044.
- Iris 1.8.14 release-aligned source snapshot eb7afb99f747cc8ed5ee4072119539035d33cefd.
- Minecraft 1.21.1, NeoForge, OpenGL 3.3.

The Iris source snapshot is not binary attestation of the exact NeoForge JAR. The target JAR's bytecode and runtime call order still need inspection.

## Executive findings

The existing vertex composition pipeline has a useful mapping foundation, but it does not yet prove the final Iris vertex/fragment interface. Three concrete issues must be handled before Tier 1 can be considered:

1. **Transform order is part of the ABI.** Flywheel's AST builtin rewriter expects legacy gl_* identifiers. Iris' VanillaTransformer later rewrites those identifiers into Iris inputs/uniforms. Therefore RenderCore composition must happen after JCPP expansion but before Iris' TransformPatcher applies VanillaTransformer. Running the Flywheel rewriter on already Iris-patched source silently misses the inputs.
2. **Vertex color modulation is not preserved by the current mapping.** The current rewrite maps gl_Color directly to flw_vertexColor (plus AO in the light-LUT world path). Iris' normal gl_Color mapping is iris_Color * iris_ColorModulator. Bypassing that mapping drops Iris/Minecraft color modulation unless RenderCore explicitly carries an equivalent modulation value through a supported uniform/binding or performs a later controlled transform.
3. **The gl_MultiTexCoord2 alias is not consumed by the Flywheel rewrite.** Iris later aliases it to gl_MultiTexCoord1 and maps that to its iris_UV2 input. Flywheel's gl_MultiTexCoord1 mapping instead uses flw_vertexLight, which includes per-instance light override. This can make shaderpacks using the alias observe mesh-only light coordinates rather than the effective Flywheel light value. The alias must be handled consistently or explicitly rejected.

These are source-contract findings, not claims that a particular shaderpack has already failed at runtime.

## Transform order: exact source evidence

Iris' TransformPatcher operates on sources with ordinary preprocessor directives already removed. Before applying its per-stage transformers, it rejects identifiers with internal iris_, irisMain, and moj_import prefixes. For a vanilla program it then invokes VanillaTransformer.transform(...) and the common transformer.

The Iris 1.8.14-aligned VanillaTransformer performs, among other changes:

- gl_MultiTexCoord2 is renamed to gl_MultiTexCoord1.
- gl_MultiTexCoord0 is replaced with iris_UV0 when the selected format has UV0.
- gl_MultiTexCoord1 is replaced with iris_UV2 when the selected format has light, or a fullbright constant otherwise.
- gl_Color is replaced with iris_Color * iris_ColorModulator (with a special alpha-test variant).
- gl_Normal is renamed to iris_Normal when the format has a normal.
- gl_Vertex is replaced with Iris' position input, with a special line-rendering wrapper.
- ftransform() is supplied/rewritten through Iris' matrix semantics.

The current RenderCore FlywheelIrisVertexSourcePipeline.compose calls FlywheelVertexBuiltinRewriter before the Iris shader factory. That ordering is compatible only if its Iris source argument is JCPP-expanded, but not yet passed through Iris' TransformPatcher. The current phrase “preprocessed by Iris/JCPP” is ambiguous and must be tightened in API docs and runtime checks.

Required boundary:
- Input to RenderCore composition: Iris/JCPP-expanded shaderpack source, with the original legacy built-ins still present and no Iris-internal transformed identifiers.
- Output from RenderCore composition: merged source passed once through the normal Iris TransformPatcher path.
- Never pass an already Iris-patched source through the Flywheel legacy builtin rewriter.

Source references:
- [Iris TransformPatcher](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/TransformPatcher.java)
- [Iris VanillaTransformer](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/transformer/VanillaTransformer.java)
- [Iris CommonTransformer](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/transformer/CommonTransformer.java)
- [Iris EntityPatcher](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/transformer/EntityPatcher.java)

## Flywheel builtin mapping versus actual source semantics

Flywheel 1.0.7-48 declares the following vertex-stage outputs in internal/api_impl.vert:
- flw_vertexPos: vec4
- flw_vertexColor: vec4
- flw_vertexTexCoord: vec2
- flw_vertexOverlay: flat ivec2
- flw_vertexLight: vec2
- flw_vertexNormal: vec3
- flw_distance: float

Its vertex input layout loads mesh color/UV/overlay/light/normal. flw_vertexLight is normalized by dividing packed light coordinates by 256. The transformed/oriented/posed instance templates then apply an effective light value using max(vec2(i.light) / 256.0, flw_vertexLight).

The RenderCore rewriter's gl_MultiTexCoord1 -> vec4(flw_vertexLight * 256.0, 0.0, 1.0) mapping is therefore grounded for the effective Flywheel light coordinate on the ordinary world path. It is not equivalent to Iris' raw mesh UV2 when per-instance light is brighter.

Source references:
- [Flywheel api_impl.vert](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/api_impl.vert)
- [Flywheel vertex_input.vert](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/vertex_input.vert)
- [Flywheel transformed instance vertex](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/instance/transformed.vert)
- [Flywheel oriented instance vertex](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/instance/oriented.vert)
- [Flywheel posed instance vertex](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/lib/resources/assets/flywheel/flywheel/instance/posed.vert)

### Required alias handling

The current rewriter handles gl_MultiTexCoord1 in the world pass but does not explicitly handle gl_MultiTexCoord2. Iris later aliases gl_MultiTexCoord2 to gl_MultiTexCoord1, then resolves it to its ordinary iris_UV2 input. That bypasses Flywheel's effective per-instance light value.

A safe implementation must choose one of:
- Rewrite both legacy aliases to the same effective Flywheel light expression before Iris transforms the source; or
- Reject programs that reference gl_MultiTexCoord2 until the alias contract is implemented.

Do not silently let the alias resolve to the mesh-only Iris UV2 attribute. Test world and shadow passes separately; the existing intentional shadow behavior that leaves gl_MultiTexCoord1 untouched must not be changed without a shadow-specific mapping.

## Color modulation ownership

The current RenderCore mapping replaces gl_Color with flw_vertexColor or flw_vertexColor * vec4(_flw_ao, _flw_ao, _flw_ao, 1.0).

Iris' normal vanilla transformation instead replaces gl_Color with iris_Color * iris_ColorModulator (or its alpha-test-specific form). Iris' EntityPatcher also captures the source vertex color into iris_vertexColor for overlay/entity handling. A direct Flywheel rewrite bypasses the normal iris_ColorModulator multiplication, and it may also affect the source color observed by Iris' injected overlay/entity code depending on the exact transform ordering.

Do not simply insert an iris_* identifier into the pre-transform source: Iris' TransformPatcher explicitly rejects internal iris_* references at its input boundary.

Candidate solutions to evaluate:
1. Add a RenderCore-owned color-modulator uniform with a documented binding to the same per-draw modulation value Iris uses, then map Flywheel vertex color through it; or
2. Add a narrowly scoped post-Iris-transform AST pass that replaces only the intended Iris color input expression with the Flywheel effective color while preserving the modulator and EntityPatcher behavior.

Both require exact target-artifact ABI confirmation and fixture coverage. Until then, color-modulated materials are not proven Tier 1 compatible.

## Fragment interface validation is still missing

The existing IrisFlywheelVertexSourcePreflight checks version, one main function and a gl_Position token. It does not compare the final vertex outputs against the final fragment inputs.

Before any Tier 1 gate can open, add a stage-pair interface validator over the final Iris-transformed sources. It must compare:
- every fragment-stage user input against a vertex-stage output;
- name and GLSL type, including arrays and array dimensions;
- interpolation qualifiers (flat, smooth, noperspective);
- explicit layout(location) and component assignments where present;
- integer/bool varyings requiring flat interpolation;
- geometry/tessellation stage interfaces if those stages are present (initial Tier 1 should reject them unless explicitly supported);
- Iris-injected entityColor, iris_vertexColor, iris_entityInfo, and fog varyings when their corresponding inputs/features are active.

The validator must run after Iris has applied the same patch parameters to both stages, because Iris can inject/rename varyings and can add pass-through stages. A pre-Iris comparison is useful for source diagnostics but is not a substitute for the final link interface.

The final OpenGL 3.3 driver link remains authoritative. Static AST validation is a fail-fast diagnostic, not a replacement for compiling and linking the actual program.

## Minimum fixture matrix

### Transform-order fixtures
- Raw JCPP-expanded source containing legacy built-ins: Flywheel rewrite must replace expected references.
- Already Iris-transformed source containing iris_UV0, iris_Normal, or iris_ColorModulator: reject before attempting a second legacy rewrite.
- Verify Iris' normal transform still runs exactly once after composition.
- Verify no source-level iris_* internals are injected before TransformPatcher.

### Input mapping fixtures
- gl_Vertex, gl_MultiTexCoord0, gl_Normal, gl_Color, gl_MultiTexCoord1, gl_MultiTexCoord2, and ftransform().
- World versus shadow gl_MultiTexCoord1 behavior.
- Light-LUT AO color mapping versus non-LUT and shadow mapping.
- Instance light brighter than mesh light; both aliases must see the same effective value.
- ColorModulator non-identity value; output must match Iris' normal semantics.
- Iris entity overlay/entity ID path; injected values must remain correct.
- Extended attributes at_tangent, at_midBlock, mc_Entity, mc_midTexCoord with dimension and mutation fixtures.

### Stage-pair fixtures
- Simple shaderpack with one smooth vec2 varying.
- Flat integer varying.
- Multiple varyings, arrays and explicit locations.
- Mismatched type, name, interpolation or location must reject with typed diagnostics.
- Iris-injected overlay/entity/fog varyings.
- Geometry/tessellation stages rejected until supported.
- Shader reload and program-role change invalidate cached interface results.

## Implementation recommendation

Do not open the fragment gate or change DrawManager activation based on the current vertex preflight. The next code slice should:
1. Tighten the documented source boundary to “JCPP-expanded, pre-Iris-TransformPatcher”.
2. Add a fail-closed transform-stage marker/guard.
3. Resolve the gl_MultiTexCoord2 alias.
4. Preserve Iris ColorModulator/entity-overlay semantics.
5. Add a final vertex-output/fragment-input interface validator.
6. Compile/link real Iris-transformed source with the exact Iris 1.8.14 target artifact on OpenGL 3.3.

No broad MakeUp, DH, Create or Aeronautics compatibility claim follows from source-level fixtures alone.
