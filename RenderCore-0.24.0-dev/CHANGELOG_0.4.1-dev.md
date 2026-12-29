# RenderCore 0.4.1-dev

## Added
- Dedicated diagnostic log at `<gameDir>/logs/rendercore.log`.
- Startup/session header with the RenderCore version and absolute log path.
- Render-target probe enable/disable, allocation, bind, release, and failure events in the dedicated log.
- FrameLedger summaries duplicated to the dedicated log when Frame Ledger is enabled.
- Configuration load/save errors are recorded in the dedicated log.
- Verbose configuration details are written only when Verbose Diagnostics is enabled.
- Log rotation: when the active log reaches 2 MiB, the previous log is moved to `rendercore.log.1`.

## Notes
- The normal NeoForge `latest.log` remains available; this file is a focused RenderCore-only diagnostic stream.
- The log records only events emitted by RenderCore code, not raw OpenGL/driver messages from other mods.
