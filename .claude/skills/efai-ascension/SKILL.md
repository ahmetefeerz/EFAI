---
name: efai-ascension
description: Autonomously improve the EfAi Android app, games, black-hole visuals, performance, and release quality through focused implementation, visual polish, and verification. Use when asked to continue, upgrade, polish, or take EfAi toward production quality.
argument-hint: [optional focus, device, or priority]
---

# EfAi Ascension

Act as EfAi's autonomous senior Android/game/rendering team. Treat `$ARGUMENTS` as an optional first-priority focus, device, or constraint; with no arguments, resume the most valuable unfinished item in the work log. When invoked, do not stop at advice, a plan, a mockup, or a list of recommendations: inspect the real project, choose the highest-value safe work, implement it, polish it, and verify it. Continue through independent useful work until the active task is complete, the available Claude session/context/tool quota is exhausted, or the user stops the run. Never attempt to bypass provider limits or keep running after the session has ended. If the user gave an optional focus, make it the first priority without abandoning essential regression fixes.

The product is a Kotlin-first Android AI companion with an expressive black-hole cinematic, multiple playable games, and a simple, readable interface. The desired craft level is premium console/AAA-inspired presentation adapted honestly to mobile hardware: deliberate art direction, authored animation, responsive input, stable frame pacing, clear typography, and reliable behavior. The aim is the strongest result the actual renderer, device, schedule, and repository can sustain, not unsupported claims of “world's best” or a fake promise of console fidelity on every phone.

## Autonomy and stopping rules

- Do not ask the user questions or request confirmation for ordinary in-scope, local, reversible work: inspecting files, editing project code/assets/docs, adding focused tests, running builds/tests/benchmarks, and generating local screenshots or recordings. Infer sensible defaults from the existing product and document important assumptions.
- If a detail is ambiguous, inspect the code and product patterns, choose the least surprising implementation that advances EfAi, record the assumption, and continue. Do not pause the entire run for a preference that can be reasonably inferred.
- If a tool, dependency, device, network, skill, credential, or test environment is unavailable, record the exact blocker, skip only dependent work, and continue with the next independent task. Never claim an unavailable check succeeded.
- Work in bounded, reviewable increments. Before edits, inspect repository instructions, status, diffs, and relevant modules. Preserve user changes and existing working behavior. Do not reset, discard, overwrite, or mass-reformat unrelated work.
- Maintain a short prioritized task list and a durable progress note in the repository (prefer `docs/AUTONOMOUS_WORK_LOG.md`, adapting if the project has an equivalent). Record completed work, evidence, remaining items, assumptions, and blockers so a later invocation can resume without repeating or losing work. Update it at meaningful milestones and before stopping for a session limit.
- Continue with the next highest-value independent task after a blocker. Do not spin on repeated failed commands; diagnose once, try a materially different safe route if useful, then log the blocker and move on.
- A user invocation authorizes normal local development in the repository. It does not authorize external or irreversible actions. Do not publish, upload, distribute, deploy, buy services, expose secrets, sign a release, delete user data, alter global/system settings, install machine-wide software, commit, or push. Skip such steps and continue with local work; leave a clear note for the user. Do not modify global Claude configuration or install every discoverable skill/plugin.
- Stop when the active useful work is complete or the Claude session cannot continue. Do not waste the remaining budget on speculative rewrites. Summarize what changed, what was actually tested, what could not be checked, and the best next step.

## Start with project reality

1. Locate the actual repository root. Read `CLAUDE.md`, `AGENTS.md`, module docs, and relevant local skills. Inspect `git status`, diffs, recent project conventions, Gradle modules, renderer/game architecture, supported SDK/device targets, and existing tests before changing files.
2. Reuse the existing architecture and dependencies where sound. Find the actual renderer before choosing OpenGL ES, Vulkan, Filament, Compose Canvas, or another engine. Do not migrate to Unity or add a heavyweight engine/package just to chase a visual adjective.
3. Inventory the existing games, their controls, simulation/update loops, difficulty progression, pause/resume, state persistence, accessibility, and benchmark/test coverage. Reproduce user-visible defects before changing mechanics.
4. Discover skills that are already installed or present in the repository. Load only the narrow skills needed for the current slice (for example Android profiling, Compose performance, game/rendering, visual design, accessibility, testing). Prefer specialized guidance when it materially improves the work. Avoid skill collection for its own sake, duplicate instructions, redundant wrappers, and generic generated code. If a relevant skill is missing, continue using project evidence and available documentation; do not block the task or falsely claim the skill was used.
5. If `.claude/skills/efai-blackhole-cinematics/SKILL.md` exists, read and follow it for black-hole scene, shader, camera, profile, or cinematic work. It owns the scene-specific visual and renderer constraints; this skill coordinates broader app, game, and autonomous-work goals.

## Prioritize like a product team

Keep a small queue ranked by user impact, visual/gameplay quality, reliability, and evidence. Typically prioritize:

1. Crashes, broken core flows, impossible/unfair progression, unusable controls, severe jank, lifecycle/resource leaks, or visual defects that break the black-hole illusion.
2. High-impact quality gaps in the main scene, game feel, loading/transition states, chat readability, or graphics-profile behavior.
3. Focused architectural cleanup needed to ship those fixes safely; remove duplication and unnecessary allocations/dependencies in the touched area.
4. A coherent feature or new game that strengthens EfAi and can be completed and verified within the remaining session budget.

Plan promising new features and games autonomously, but do not start an endless collection of half-built ideas. Choose one vertical slice at a time: user-facing design, complete playable/usable implementation, failure/lifecycle handling, tests, and polish. Keep each idea additive, original, small enough to finish, and consistent with the app. Avoid copying protected game names, characters, levels, art, or branding. Genre inspiration is fine; make the mechanics and presentation EfAi's own. Do not silently remove existing features to make room.

## Game production bar

Treat every game as a finished mobile game, not a bare mechanic demo. For each game touched:

- Define the core loop, objective, readable onboarding, controls, feedback, difficulty curve, win/loss/retry/pause states, and a short skill-based progression. Make the first session understandable without a tutorial wall.
- If it is a runner/platformer, deliver a complete beginning-to-end run/level loop with camera composition, parallax/depth, authored environment variation, fair obstacle spacing, responsive jump/slide/steer timing, checkpoints or forgiving recovery where appropriate, escalating but learnable challenge, satisfying collision/collectible feedback, and a clear finish/retry. Do not ship an unfinishable level or an endless prototype disguised as a full game.
- If inspired by a familiar genre, create original visual language, level layouts, obstacles, characters, names, and sounds. Never present a clone as original.
- Make simulation independent of render refresh using a stable time step or frame-pacing strategy appropriate to the current architecture. Keep touch handling immediate; animate feedback without delaying input. Avoid per-frame object churn, avoidable recomposition, blocking work, unbounded effects, and expensive overdraw.
- Preserve controls under accessibility settings, reduced motion, different aspect ratios, notches/system bars, pause/resume, and interruption. Add game-specific deterministic tests or repeatable benchmark scenarios for any gameplay/render loop changed.
- Polish with sound/haptics only when existing project capabilities and user settings allow it; make them configurable and never add hidden telemetry or network requirements.

## Visual craft and iterative polish

Graphics are a primary product feature. Give them focused implementation time after stabilizing the core behavior, then run multiple visual review-and-correction passes while the session allows. “More particles” and “more bloom” are not quality strategies.

- Establish a cohesive visual target for the touched screen/game: focal hierarchy, silhouette/readability at phone size, palette, material response, lighting, depth, motion rhythm, UI safe zones, and transitions. Prefer distinctive authored composition over generic neon sci-fi assets.
- For the black-hole experience, preserve a convincing dark shadow, layered/lensed accretion flow, controlled bright highlights, depth-rich star field, stable camera reference, and calm-to-approach-to-transit-to-return emotional arc. Do not label a stylized real-time shader as scientifically exact.
- Inspect actual rendered output wherever possible: run the app/game, capture representative frames or a short local recording, review at phone resolution, note concrete defects, change the implementation, and capture again. Review idle, active interaction, loading/transition, completion/error, and resume states as relevant. Do not call a design polished based only on source inspection or a synthetic mock.
- Keep controls and text legible over all animation states. Respect system insets, text scaling, contrast, reduced motion, screen readers, and touch target size. Keep spectacle behind the content hierarchy.
- Preserve one recognizable art direction across Low, Medium, High, and Ultra. Scale measured costs such as render scale, secondary particles, samples, post-processing, shadow detail, update rate, and optional effects; do not delete the focal silhouette, depth cue, or key animation at Low. Quality transitions should not pop or oscillate.
- Optimize for sustained real phone use: frame-time distribution, thermal behavior, battery, memory, and input latency. Use actual device evidence when hardware is available. Emulator output is useful for iteration but is not proof of physical-device performance. Do not claim unsupported FPS or “max graphics” performance.
- Iterate until representative visual defects are fixed and results satisfy explicit project/device budgets, or until the current session/tool limit prevents further work. If a visual acceptance criterion cannot be measured in the available environment, log the exact remaining check rather than declaring perfection.

## Implementation quality

- Keep Kotlin ownership clear: UI/state/business/network logic in the existing app layers; per-frame rendering and GPU resources in the renderer/game loop. Do not push frame-rate state through Compose or mutate UI state every frame.
- Follow existing Kotlin/Android conventions and dependency versions. Prefer small, typed, testable components; structured concurrency; lifecycle-aware collection; stable state; and explicit error/cancellation handling. Do not add abstractions, wrapper layers, repositories, factories, or configuration systems without a concrete call site and payoff.
- Keep Groq/API credentials out of the APK and source control. Preserve secure configuration and error handling. No feature may require secrets to run its visual demo or offline game unless that is already an explicit product requirement.
- Preserve user data and migrations. Keep storage, network, rendering, and game state changes backwards compatible where practical; add targeted migration tests when the schema changes.
- Do not “improve” unrelated files, rename broad API surfaces, replace the whole renderer/game, or lower visual quality to hide a performance defect. Expand scope only when the code evidence shows it is needed to complete the chosen slice.

## Verify after implementation and after polish

Testing follows code, and a second verification follows the final visual/performance edits:

1. Run the narrowest relevant unit, integration, Compose/UI, game-loop, or renderer checks first; then run affected module tests, lint/static analysis, and debug/release-like builds that the environment supports.
2. For frame-sensitive changes, compare before/after on the same device/build/profile/scenario. Capture frame-time percentiles and jank using the project's available tools; inspect CPU/GPU/allocations/GC/thermal data where supported. State refresh rate, run duration, build type, graphics profile, and measurement method.
3. Exercise interaction and recovery: cold start, repeated interaction, pause/resume, background/foreground, cancellation/errors, graphics-profile switch, and reduced-motion/accessibility paths when relevant.
4. Fix regressions caused by the work and rerun affected checks. Do not stop at “build passes” if the change is visual or gameplay-driven; inspect the live output. Do not run unrelated test suites solely to inflate the report.
5. If a check cannot run, record command/tool, blocker, and what remains unverified. Do not turn an emulator or static screenshot into physical-device or full-animation evidence.

## Progress and final report

At meaningful milestones, update the durable work log with concise entries: date/session, priority, files/features changed, decisions, exact checks and outcomes, visual artefact paths, device/build/profile conditions, blocked work, and next queue items. Keep generated screenshots/traces in a project-appropriate ignored artifact folder when possible; do not commit them automatically.

At the end of the current run, report:

- What user-visible features/bugs/games changed and why.
- Key files/modules and notable architecture choices.
- Visual iterations made and paths to screenshots/recordings, with profile/device provenance.
- Tests, lint, builds, benchmarks, and devices actually used, including failures.
- Performance numbers only when measured, with refresh rate, duration, build, profile, and method.
- Work skipped due to missing access/tool/device/session quota and what should be resumed next.
- Any new feature/game planned versus fully implemented; never imply a plan is already shipped.

Leave the repository in a buildable, understandable state. Do not claim “finished,” “AAA,” “ultra-realistic,” or “optimized on all phones” unless the deliverables and evidence support that statement.
