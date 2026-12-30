# Iris/Flywheel post-transform vertex color adapter

## Contract

The Iris/Flywheel vertex source adapter must not replace legacy `gl_Color` before Iris sees it. Iris' vanilla transformer maps the vertex color input to `iris_Color * iris_ColorModulator` and injects the `iris_Color` input plus the ColorModulator uniform. Iris' entity patcher may also generate a raw `iris_vertexColor = iris_Color` passthrough for fragment-stage overlay/entity logic.

The RenderCore mixin runs at RETURN from Iris' `TransformPatcher.transformInternal`, after all Iris AST patchers have completed. It is restricted to `Patch.VANILLA` and only activates when the input vertex source contains Flywheel's global vertex ABI.

The adapter:
1. Requires exactly one global `out vec4 flw_vertexColor;`.
2. Removes exactly one injected global `in vec4 iris_Color;` declaration.
3. Rewrites all remaining identifier references `iris_Color` to `flw_vertexColor`.
4. Leaves `iris_ColorModulator` untouched.
5. Therefore turns the normal color expression into `flw_vertexColor * iris_ColorModulator`, while the EntityPatcher raw passthrough becomes `iris_vertexColor = flw_vertexColor`.
6. Rejects duplicate or missing declarations/references rather than compiling an ambiguous source.

The final source map is copied into an EnumMap and returned to Iris before its shader compilation stage.

## Light-LUT AO

The previous world light-LUT path multiplied Flywheel vertex color by `vec4(_flw_ao, _flw_ao, _flw_ao, 1.0)`. That behavior must remain before Iris' ColorModulator.

When `Options.useLightLut` is enabled for a non-shadow pass, the pre-transform rewriter inserts the private preprocessor marker `#define rendercore_flywheel_light_lut_enabled 1` immediately after the version directive. It deliberately remains a preprocessor directive rather than a global `const`: GLSL requires `#extension` directives to precede non-preprocessor tokens, and shaderpacks may place extensions after `#version`. A `#define` before those extensions does not introduce a shader-language token. The post-transform bridge detects this marker in the original raw stage source (the GLSL token scanner intentionally skips preprocessor directives). The post-transform Mixin detects that marker in the original stage source and maps `iris_Color` to:

`flw_vertexColor * vec4(_flw_ao, _flw_ao, _flw_ao, 1.0)`

Iris' subsequent ColorModulator expression remains intact. If light-LUT mode is marked but `_flw_ao` is absent, the adapter rejects the program. Shadow passes do not receive the marker and therefore do not apply the world AO multiplier.

## Mixin safety

The mixin targets Iris `TransformPatcher.transformInternal(String, Map, Parameters): Map` at RETURN. The RenderCore mixin plugin checks the exact method descriptor and static modifier before applying the mixin. It also checks `Parameters.patch == Patch.VANILLA`.

This is a runtime ABI guard, not proof that the exact Iris NeoForge 1.8.14 JAR bytecode was independently inspected. If the target method descriptor differs, the mixin is skipped.

## Scope and limitations

- The color adapter is a source transformation only; no GL state or texture binding is changed.
- It does not activate the Flywheel draw path or open the fragment ownership gate.
- The post-transform stage interface validator is integrated separately in child PR #71.
- OpenGL 3.3 compile/link and in-game Iris 1.8.14 + MakeUp + Distant Horizons validation remain required.

## Source references

- [Iris VanillaTransformer](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/transformer/VanillaTransformer.java)
- [Iris EntityPatcher](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/transformer/EntityPatcher.java)
- [Iris TransformPatcher](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/pipeline/transform/TransformPatcher.java)
- [Flywheel api_impl.vert](https://github.com/Engine-Room/Flywheel/blob/dbc2c6318e7626298948e6d75734350a2cd99044/common/src/backend/resources/assets/flywheel/flywheel/internal/api_impl.vert)
