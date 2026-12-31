# Flywheel registration-only probe

## Purpose

This is a deliberately inert, opt-in milestone for validating the Flywheel bootstrap boundary before any RenderCore engine or draw manager is allowed to activate.

The probe registers `rendercore:registration_probe` with priority `499`, but its `supported()` supplier is permanently `false`. Its Engine factory throws if it is ever called. This is intentional: Create/Flywheel visuals require a real visualization context and instancer provider, so a dummy Engine must never be selected.

## Enable only in a development launch

Pass this JVM system property to the NeoForge client:

```text
-Drendercore.flywheel.registrationProbe=true
```

The property defaults to false. Normal RenderCore launches do not load the Flywheel-linked probe class and do not register an extra backend. The optional `flywheel` dependency is ordered `AFTER` and constrained to the compile target range so that, when the probe is enabled, Flywheel's own mod constructor initializes its API and built-in backends first.

## Expected outcomes

- `SKIPPED_NOT_INSTALLED`: property enabled but Flywheel absent.
- `REGISTERED`: unique ID registered before registry freeze.
- `ALREADY_REGISTERED`: this class already registered the ID; no second registration is attempted.
- `ID_CONFLICT`: another backend already owns the probe ID; no override is attempted.
- `REGISTRY_FROZEN`: registration was too late; no mutation is attempted.
- `FAILED`: classloading, ABI, or registration failure was caught at the optional integration boundary.

Successful registration logs the backend ID, `supported=false`, and the guarded Engine factory. The ID will appear in Flywheel's backend registry/config choices while the probe is enabled. Do not select it manually: because it is intentionally unsupported and has priority 499, a manual selection can fall back only to lower-priority entries (including `flywheel:off`) and may disable Flywheel visuals. Leave the existing configured backend untouched. With the normal stock/Colorwheel 500-tier choices preferred, the probe remains below them and is not selected as the default. Create visuals must remain on the existing path.

## Safety constraints

- No GL calls, shader compilation, buffer allocation, or Iris pipeline access.
- No Engine is instantiated.
- No user config is edited and no backend selection is rewritten.
- No change to the normal OpenGL renderer path when the property is absent.
- Priority 499 remains provisional; this probe does not validate Colorwheel's published binary priority table.
- The probe is not a functional renderer and must not be described as one.

## Validation still required

The Gradle build is configured to compile against RenderCore's declared Flywheel `1.0.7-48` artifact, but this stacked PR has not received a CI run yet. A NeoForge 21.1.265 dev launch with Flywheel installed is still required to verify constructor ordering, the runtime mod version string, registry state, and unchanged Create visuals. Repeat with Flywheel absent and with the property disabled. Do not ship a user-facing JAR from this probe.
