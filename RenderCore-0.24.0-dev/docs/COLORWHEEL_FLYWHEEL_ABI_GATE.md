# Colorwheel Flywheel ABI gate — source audit

Status: source-derived compatibility evidence only. This is not a runtime qualification of Colorwheel or RenderCore on the user's modpack.

## Build baseline inspected

Colorwheel branch `1.21.1/dev`, whose Gradle metadata declares:
- Colorwheel 1.3.3.
- Minecraft 1.21.1.
- NeoForge 21.1.219.
- Flywheel 1.0.6.
- Iris 1.8.8.
- Sodium 0.6.13.

The public 1.21.1 NeoForge release 1.3.3 exists, but these source dependency pins remain older than the RenderCore target (NeoForge 21.1.265, Sodium 0.8.15, Iris 1.8.14-beta.1, Flywheel 1.0.7-48). A release number does not establish that its implementation was compiled or tested against the newer target binaries.

## What the Flywheel version gate actually does

In `MixinPlugin.onLoad()`, Colorwheel reads `ClrwlXplat.INSTANCE.getFlywheelLibVersion()` and defines the compatibility threshold as 1.0.6.

Its Flywheel mixin selection is:
- `v10000` mixins when the detected library version is below 1.0.6.
- `v10006` mixins when the detected library version is 1.0.6 or newer.

The NeoForge version reader parses the first three numeric components of the Flywheel version string. Therefore a version string like `1.0.7-48` is normalized to the comparison tuple 1.0.7. On that reported version, Colorwheel's selector would choose the `v10006` mixin family.

The selected NeoForge `v10006` mixin targets Flywheel's `dev.engine_room.flywheel.lib.model.baked.NeoforgeMeshEmitter` and bridges Iris' `BlockSensitiveBufferBuilder` metadata through its mesh emission path. This is evidence that Colorwheel treats 1.0.6+ as one broad ABI family; it is **not** evidence that every 1.0.6+ binary has identical methods, descriptors, local-variable layout, or semantics.

## Implications for RenderCore

1. Do not copy Colorwheel's broad `>=1.0.6` test as RenderCore's ABI proof.
2. For Flywheel 1.0.7-48, validate the actual class origin and inspect the exact runtime descriptors for every required hook.
3. Treat the v10006 mesh-emitter bridge as a useful test target, especially for block-sensitive vertex metadata, but independently validate it against the exact embedded Flywheel artifact.
4. Keep mesh metadata validation separate from shader compilation and Iris pass lifecycle validation.
5. The Colorwheel branch also compiles against Iris 1.8.8. Any Iris 1.8.14 pipeline mixin, accessor, or captured local must be independently checked before use.
6. Do not combine Colorwheel with Iris Flywheel Compat: Colorwheel's NeoForge publication metadata explicitly declares Iris Flywheel Compat as a conflict. They are alternative integration paths, not additive layers.

## Source files inspected

- `gradle.properties`: dependency version pins.
- `neoforge/build.gradle`: Flywheel/Iris compile and runtime dependencies.
- `common/.../MixinPlugin.java`: version-family mixin selector.
- `neoforge/.../ClrwlNeoForgeXplat.java`: Flywheel backend/API version parsing.
- `neoforge/.../mixin/flw/v10006/NeoforgeMeshEmitterMixin.java`: 1.0.6+ mesh-emitter bridge.
- `neoforge/src/main/resources/colorwheel.neoforge.mixins.json`: required mixin config and default injector requirement.

Upstream source: https://github.com/djefrey/Colorwheel/tree/1.21.1/dev
