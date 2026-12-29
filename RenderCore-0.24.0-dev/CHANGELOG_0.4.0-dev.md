# RenderCore 0.4.0-dev

## Added
- Configurable telemetry overlay anchor: all nine screen positions.
- Signed X/Y pixel offsets with screen-edge clamping.
- Persistent overlay placement settings.
- Optional off-screen render-target probe. It creates a separate color/depth target at the selected render scale, binds it once when dimensions change, restores Minecraft's main target, and releases the test buffers when disabled.
- Render-target probe reports native/target dimensions and failures to `latest.log`.

## Important limitation
- The probe is a capability/lifecycle test only. It does not redirect world rendering or composite the target to the screen. The next milestone is a passthrough world-target swap at 100%, then world-only scaling and composition.
