# Iris #3346 — Distant Horizons compatibility regression and resolution

Status: upstream regression note. This is not a confirmed failure on the RenderCore target stack.

## Reported failure

Iris issue [#3346](https://github.com/IrisShaders/Iris/issues/3346) reports a shader-pipeline creation failure on Minecraft 1.21.1 / NeoForge 21.1.248 with Iris 1.8.14-beta.1 and Distant Horizons 3.3.0. The failure occurs in Iris' `DHCompatInternal` constructor: `DhApi$Delayed.configs` is null when Iris calls the DH graphics configuration API.

The reporter's environment used a GTX 1650 and Prism Launcher. The shader pack was Complementary Unbound r5.7.1 with Euphoria Patches 1.8.6. The stack trace also shows Colorwheel mixins applied to Iris' pipeline classes, but the reported exception is the DH API configuration access; the trace does not establish Colorwheel as the cause.

## Upstream resolution

The issue author reported on 2026-09-19: **"Problem fixed in DH 3.3.1."** The RenderCore target uses Distant Horizons 3.4.1, which is newer than that stated fix.

Therefore:
- Treat #3346 as a historical regression test and compatibility note.
- Do not classify it as a known blocker for DH 3.4.1.
- Do not add a RenderCore workaround for this NPE without a fresh reproduction on the exact target versions.
- If the failure reappears, capture the exact DH jar/version and the full `DHCompatInternal` cause chain before attributing it to Iris, DH, or a third-party pipeline mixin.

## RenderCore qualification

Keep a basic regression check in the Iris + DH qualification pass:
1. Start with Iris 1.8.14-beta.1 and DH 3.4.1.
2. Enable the shader pack and confirm pipeline creation completes.
3. Repeat after shader reload, resource reload, world re-entry and dimension transition.
4. Record the DH API/config initialization point and exact runtime mod provenance if the pipeline fails.

This issue is separate from RenderCore PR #12's depth-target identity/re-attachment guard and from Iris #3543's stale depth-format metadata report. Neither mechanism should be presented as a fix for #3346.

## Source

- Iris issue #3346: https://github.com/IrisShaders/Iris/issues/3346
