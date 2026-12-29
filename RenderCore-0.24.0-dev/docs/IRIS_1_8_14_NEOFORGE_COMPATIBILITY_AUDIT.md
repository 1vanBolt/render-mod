# Iris 1.8.14 Beta 1 — NeoForge 1.21.1 Compatibility Audit

Status: evidence register and test-plan update. This document does not diagnose the user's current runtime or claim that all reports share one root cause.

## Target environment

User's RenderCore test target:
- Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21.
- Iris 1.8.14-beta.1+1.21.1-neoforge.
- Sodium 0.8.15.
- Create 6.0.10, Aeronautics 1.3.3, Sable 2.0.7, Flywheel 1.0.7-48 (NTM embedded copy observed).
- MakeUp shader pack, Distant Horizons and Veil.

The Iris release is published as Iris 1.8.14 Beta 1 for NeoForge 1.21.1, uploaded 2026-06-13. Its release note says it updates to Sodium 0.8 and fixes some older bugs. That is version/platform metadata, not a guarantee of compatibility with every Sodium 0.8.x or mod combination.

## Relevant upstream reports

All reports below are upstream issue reports, not independently reproduced by RenderCore. They establish test cases and risk areas only.

| Report | Observed setup and symptom | Relevance / confidence |
|---|---|---|
| [Iris #3283](https://github.com/IrisShaders/Iris/issues/3283) | Iris 1.8.14-beta.1 on NeoForge 1.21.1: block entities such as chests/beds absent from shadowtex0/1 while terrain shadows render. Replacing Iris with 1.8.12 reportedly restores block-entity shadows. | High relevance to Flywheel block entities and shadow pass. Report has a Sodium version inconsistency: reproduction steps name 0.8.12, environment block says 0.6.13. Keep this caveat. |
| [Iris #3399](https://github.com/IrisShaders/Iris/issues/3399) | Create 6.0.10 + Iris 1.8.14-beta.1 + Sodium 0.8.13: Large Water Wheel disappears beyond 64 blocks when shaders are enabled, while vanilla shows it. Shader list explicitly includes MakeUp Ultra Fast. | Very high relevance: a direct Create block-entity distance regression report, and MakeUp was among the tested packs. Does not prove MakeUp is the root cause or that every block entity is affected. |
| [Aeronautics #1251](https://github.com/Creators-of-Aeronautics/Simulated-Project/issues/1251) | Create 6.0.10, Sable 2.0.2, Aeronautics 1.3.0, Iris 1.8.14-beta.1, Sodium 0.8.12-beta.1, Flywheel 1.0.6 with `flywheel:indirect`: block-face shadows in sub-levels disappear with Iris and return when Iris is disabled. | Very high relevance to moving/sub-level rendering. This is a separate sub-level shadow-path test, not proof of the same bug as missing block-entity shadows. |
| [Aeronautics #1228](https://github.com/Creators-of-Aeronautics/Simulated-Project/issues/1228) | Create 6.0.10, Aeronautics 1.3.0, Sable 2.0.1, Iris 1.8.14-beta.1; another report uses Colorwheel instancing. Inflated airship balloon causes large shadow/depth artifact with realtime shadows; disabling realtime shadows or deflating balloon removes it. | High relevance to Aeronautics + Sable + shader shadow/depth path. Report thread includes multiple observations; avoid assigning one root cause. |
| [Iris #3318](https://github.com/IrisShaders/Iris/issues/3318) | Iris 1.8.14-beta.1 + Sodium 0.8.13 beta in a large Create/Aeronautics modpack: shader-on FPS falls sharply, one game thread heavily occupied while GPU utilization remains low. | Relevant performance test case. Render-thread submission/shadow cost is the reporter's hypothesis, not a proven diagnosis. |
| [Iris #3454](https://github.com/IrisShaders/Iris/issues/3454) | Iris 1.8.14-beta.1 + Sodium 0.8.13 on Windows 10/RTX 3050: recurring crash while shadow rendering. Reproduction and logs are absent. | Weak evidence; retain only as a general stress case, not as a diagnosed Iris defect. |

## Consequences for RenderCore bridge design

1. **Do not assume Iris shadow submission is complete.** Before adding Flywheel geometry to Iris shadow passes, independently verify that ordinary block entities are present in the shadow maps on the exact target runtime.
2. **Do not conflate main-pass visibility with shadow visibility.** A Create wheel can render in the main pass and still be absent from the shadow map; conversely a moving sub-level can have its own transform/culling failure.
3. **Do not conflate block-entity distance culling with shadow rendering.** The 64-block Create water-wheel report is a main visibility/distance test and must be measured separately from shadow-map coverage.
4. **MakeUp is not an untested pack in every upstream report.** Iris #3399 explicitly lists MakeUp Ultra Fast among shader packs tested for the Create water-wheel distance symptom. This is evidence of a reported MakeUp case, not a complete MakeUp qualification matrix.
5. **Keep the bridge fail-closed.** If the active Iris pipeline does not expose a verified shadow callback, or if a baseline block entity is already missing from the shadow pass, disable bridge shadow submission and report the limitation. Do not compensate by issuing duplicate/manual shadow draws.
6. **Measure render-thread work separately from GPU time.** Record main-pass and shadow-pass CPU durations, Flywheel submission counts, instance counts, selected backend, and GPU timings. Do not infer the cause of a low-GPU-utilization frame from FPS alone.
7. **Sub-level tests must use the exact moving-object path.** Include stationary Create block entities, assembled Create contraptions, Aeronautics sub-levels, Sable wheels/cart and shadow movement as separate fixtures.

## Required exact-stack qualification

Before enabling any Iris/Flywheel bridge for the user's target versions:

### A. Iris baseline, bridge disabled
- Test no-shader OpenGL and Iris + MakeUp.
- Confirm a vanilla chest/bed and a Create Large Water Wheel are visible at 63, 64, and 65+ blocks with the same render-distance settings.
- Inspect shadowtex0 and shadowtex1 for ordinary block entities with `shadowBlockEntities=true`.
- Repeat after shader reload, resource reload, world re-entry and dimension change.

### B. Moving and sub-level geometry
- Compare assembled and unassembled Create contraption visuals.
- Test Aeronautics sub-level block-face shadows with a moving camera and moving sun.
- Test Sable wheel/cart visuals independently from ordinary blocks.
- Check shadow map coverage separately from main color visibility.
- Record whether Flywheel backend is `flywheel:off`, `flywheel:instancing`, `flywheel:indirect`, or a bridge-owned backend.

### C. Performance
- Use a repeatable scene with a fixed number of visible Create instances.
- Record render-thread time, shadow-pass CPU time, Flywheel instance count and GPU pass timings.
- Compare shader off, MakeUp on, and bridge disabled/enabled only after visual correctness is established.
- Track p50/p95/p99 frame times and long-frame gaps; average FPS is insufficient.

### D. Failure handling
- Missing baseline shadow entities must be reported as an Iris baseline limitation, not misattributed to RenderCore.
- Missing bridge-only shadows must disable the bridge's shadow path and preserve upstream rendering.
- Stale pipeline generation, failed program link, missing material uniforms, or invalid mesh layout must prevent backend activation.
- No workaround may silently alter shader-pack settings or user configuration.

## Version caution

These upstream reports span NeoForge 21.1.233–21.1.248 and Sodium 0.8.12 beta–0.8.13. The user's NeoForge 21.1.265, Sodium 0.8.15, Create Aeronautics 1.3.3, Sable 2.0.7 and Flywheel 1.0.7-48 are newer/different. The reports justify regression tests, but do not prove the issues still reproduce on the user's exact stack.

## Sources

- Iris release metadata: https://modrinth.com/mod/iris/version/1.8.14-beta.1%2B1.21.1-neoforge
- Iris issue #3283: https://github.com/IrisShaders/Iris/issues/3283
- Iris issue #3399: https://github.com/IrisShaders/Iris/issues/3399
- Aeronautics issue #1251: https://github.com/Creators-of-Aeronautics/Simulated-Project/issues/1251
- Aeronautics issue #1228: https://github.com/Creators-of-Aeronautics/Simulated-Project/issues/1228
- Iris issue #3318: https://github.com/IrisShaders/Iris/issues/3318
- Iris issue #3454: https://github.com/IrisShaders/Iris/issues/3454


## Additional report: Iris #3543 — stale depth-format metadata and incomplete shadow FBOs

Source: https://github.com/IrisShaders/Iris/issues/3543 (opened 2026-12-13).

### Reported environment

- Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21.
- Iris 1.8.14-beta.1, Sodium 0.8.13.
- NVIDIA RTX 4060 Laptop, OpenGL 4.6.0 NVIDIA 610.91.
- Photon v1.4, Sable 2.0.6, Veil 4.3.2, Create 6.0.10, Voxy/Roxy.
- Colorwheel 1.3.3 and ThreatenGL were enabled in a later follow-up run; the reporter says the issue also persisted with Colorwheel disabled and without ThreatenGL.

### Evidence and limits

The report describes a mismatch between Iris' cached level-zero depth texture internal format and the driver's actual format in `GlFramebuffer.addDepthAttachment`:
- Cache: `GL_DEPTH32F_STENCIL8` (`0x8CAD`).
- Driver query: `GL_DEPTH_COMPONENT` (`0x1902`), 2048×2048.
- Iris consequently attempted both depth and stencil attachment for a depth-only texture.
- The reporter measured all 33 shadow FBOs as `GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT` (`0x8CD6`).
- Detaching only the stencil attachment made all 33 complete and stopped the observed GL error 1286 callbacks; restoring the attachments brought the errors back.

This is strong reproduction evidence for the reported attachment decision and its immediate effect, but it does **not** establish which allocation, texture lifetime, or cache invalidation event first made `TextureInfoCache` stale. The reporter explicitly leaves that root cause unresolved. A local call-site mixin using the driver-reported format fixed the attachment decision in a follow-up, but is a workaround, not an upstream cache-lifecycle fix.

### Distinction from RenderCore PR #12

RenderCore's existing Iris depth-attachment adapter work in [PR #12](https://github.com/1vanBolt/render-mod/pull/12) addresses a different condition: RenderCore can switch the active main depth target to a different texture whose per-target version equals Iris' cached version, causing Iris to skip its normal reattachment loop. The adapter forces Iris' existing reattachment path when texture identity changes without a version bump.

That mechanism does **not** establish or repair the TextureInfoCache format mismatch reported here. PR #12 compares texture identity/version in Iris' `RenderTargets.resizeIfNeeded()`; Iris #3543 concerns cached internal-format metadata used later when choosing depth versus depth-stencil attachment in `GlFramebuffer.addDepthAttachment`. These are separate cache/attachment decisions and must have separate regression tests. Do not treat PR #12 as a fix for Iris #3543.

### RenderCore relevance

This is directly relevant to RenderCore's depth/stencil correctness and Iris shadow-pass qualification. It is not evidence that RenderCore caused the problem, nor proof that the same mismatch occurs on the user's exact stack.

The user's target differs: NeoForge 21.1.265, Sodium 0.8.15, Sable 2.0.7 and Veil 4.6.0. Create 6.0.10 and Iris 1.8.14-beta.1 match the report. Treat the issue as a high-value regression test, not a confirmed current defect.

### Required diagnostic checks

1. When Iris shadow FBOs are incomplete or GL error 1286 appears, log the texture ID, cached internal format, actual level-zero internal format, dimensions, and attachment points at the attachment decision.
2. On contexts supporting OpenGL 4.5 DSA (or a verified equivalent extension path), compare the cache against `glGetTextureLevelParameteri(texture, 0, GL_TEXTURE_INTERNAL_FORMAT)`. Do not issue this query from a non-render thread or assume DSA availability from GPU model alone.
3. Record FBO status after each depth/stencil attachment, not only after the whole shadow target is assembled.
4. Distinguish depth-only from packed depth-stencil formats. Never attach a stencil point solely because stale metadata claims the texture is packed.
5. Keep any diagnostic read-only by default. Do not patch Iris' attachment choice or mutate user shader state without an explicit, separately reviewed compatibility implementation.
6. Re-run after resource reload, shader-pack reload, world re-entry, resize and shutdown/restart to probe cache invalidation/lifetime boundaries.

### Source

- Iris issue #3543: https://github.com/IrisShaders/Iris/issues/3543
- Iris attachment site cited by the report: https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/gl/framebuffer/GlFramebuffer.java#L27
