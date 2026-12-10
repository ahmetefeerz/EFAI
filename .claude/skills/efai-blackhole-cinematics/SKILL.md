---
name: efai-blackhole-cinematics
description: Design, implement, review, or optimize EfAi's cinematic black-hole home scene, gravitational approach, wormhole transition, orbit states, renderer integration, visual effects, asset pipeline, or Ultra/High/Medium/Low graphics profiles. Use whenever a task changes the 3D scene, its motion, visual quality, performance, or the way chat events drive it.
---

# EfAi Black Hole Cinematics

Use this skill to keep EfAi's defining visual experience coherent while making it photorealistic in style, responsive, accessible, and viable on real Android phones. Treat the black-hole scene as a carefully directed real-time cinematic that remains interactive; do not turn the chat into a game HUD or let spectacle make answers hard to read.

## Product intent

EfAi is a Kotlin-first Android AI companion. Its home scene should make the user feel as though they are observing a physically inspired black hole from a stable orbit. The core emotional arc is: calm observation, a question causes a deliberate gravitational approach, a wormhole passage bridges the wait, and the response arrives as the scene settles into a new orbit. The scene is always subordinate to comprehension, user control, battery life, thermals, and device stability.

Aim for premium, cinematic, science-inspired imagery: a dark central shadow, a bright but controlled accretion flow, gravitationally lensed light, depth-rich stars, subtle volumetric cues, restrained bloom, and a convincing sense of scale and motion. Reference images supplied by the user are visual direction for composition and energy, not assets to trace or reproduce. Inspect available reference images when present. Never claim that a stylized real-time effect is an exact astrophysical simulation; describe it as physically inspired unless it is validated as a scientific model.

## Before making changes

1. Inspect the repository, its `CLAUDE.md`/`AGENTS.md`, current UI and renderer boundaries, dependency versions, supported Android API levels, and existing graphics/performance settings. Do not assume a renderer or replace one without evidence from the project.
2. Find user-provided reference images and existing design tokens/assets. Preserve the intended black-hole silhouette and lensing cues while creating an original EfAi composition.
3. State the proposed scene/renderer boundary and the smallest useful implementation plan. Keep Android app state and business logic Kotlin-first. Keep frame-by-frame rendering and GPU work out of Compose recomposition and the main thread. Use the renderer already chosen by the project; if none exists, present a small, evidence-based renderer decision before committing to engine-specific code.
4. Identify target device classes and available test devices. If hardware or a rendering backend is unavailable, say so and avoid claiming verified performance.

## Canonical scene state machine

Represent the cinematic as explicit, testable states driven by app events. Keep the AI request lifecycle independent from renderer lifecycle; a network timeout, cancellation, retry, or background transition must not strand the scene.

| State | Visual direction | Behavior and exit |
| --- | --- | --- |
| `IDLE_ORBIT` | Stable camera; slow orbital drift; accretion flow and star field move subtly. | Long-lived home state. Preserve legibility and avoid constant high-frequency movement. |
| `QUESTION_RECEIVED` | Small, intentional light/particle response near the scene; camera begins a smooth inward arc. | Starts only after the user submits. Do not delay request dispatch for the animation. |
| `GRAVITATIONAL_APPROACH` | Lensing grows stronger; star field bends and elongates toward the black-hole region; controlled acceleration conveys pull. | Brief transition with bounded duration and intensity. Avoid disorienting spins, flashes, or camera shake. |
| `WORMHOLE_TRANSIT` | A forward tunnel/bridge formed from warped stars, spectral light, and parallax, guided by the supplied second reference's radial energy. | Represents waiting/transition, not proof that the model is still working. Show a clear, subtle loading/streaming status in the UI. |
| `ANSWER_EMERGENCE` | Camera exits into a newly composed orbital vista; energy decays into a stable accretion disk. | Coordinate with first-token/complete response events without withholding readable text. |
| `NEW_ORBIT` | New black-hole orbit, variation in disk orientation, color accents, star distribution, and camera placement. | Return to restful motion. Variation must be deterministic or persisted when useful, not random visual noise. |
| `PAUSED_OR_REDUCED_MOTION` | Freeze or simplify camera travel; retain a static, attractive scene. | Enter on app background, user pause, reduced-motion setting, or severe thermal/performance pressure. |
| `RECOVERY` | Graceful fallback to a stable low-cost orbit or static composition. | Used after renderer/context loss, asset failure, unsupported device, or critical frame budget pressure. Chat remains usable. |

Define transitions, cancellation, repeated submits, retries, process recreation, and background/foreground behavior. Events must be idempotent where practical. If an answer fails, show the error in the normal UI and transition back to a calm orbit; do not imply that a wormhole animation itself produced an answer. Never block chat input or response rendering on a cinematic completing.

## Visual direction and composition

- Build a clear focal hierarchy: black-hole shadow and lensed ring first, restrained disk/jet detail second, stars and dust third, controls and chat always readable above the scene.
- Use physically motivated cues consistently: asymmetric Doppler-brightened disk, lensing that carries disk light over and under the shadow, plausible falloff, layered parallax, and restrained volumetric scattering. Use shader or renderer capabilities that are supported by the chosen backend; do not fake depth with excessive flat glow layers.
- Preserve black levels and highlight detail. Avoid clipped white rings, oversaturated neon, uniform star noise, excessive bloom, and generic sci-fi tunnel clichés. Prefer a custom art direction and carefully tuned palette.
- Make the black-hole silhouette readable at phone size and under system bars. Keep important UI contrast stable across bright and dark scene phases; apply a subtle adaptive scrim or local backing when required.
- Direct camera motion with easing and mass. Avoid abrupt cuts unless deliberately hidden by the transit. Maintain a stable horizon/reference frame where possible; include reduced-motion behavior and never rely on motion alone to communicate state.
- Keep the scene visually alive at all quality levels. Lower tiers may reduce resolution, particles, volumetrics, reflections, post-processing, and update frequency, but must preserve the black-hole silhouette, readable lensing cue, slow orbit, and all core narrative states.
- Generate or modify materials, textures, shaders, meshes, and animation curves as reusable assets with documented color space, resolution, compression, and licensing/source provenance. Prefer authored, mipmapped, GPU-compressed textures appropriate to target devices. Avoid runtime asset downloads as a requirement for the home scene.

## Graphics profiles and adaptive quality

Implement four user-selectable profiles: **Ultra**, **High**, **Medium**, and **Low**. Keep one art direction, camera composition, scene state machine, and interaction model across all profiles. Document every quality knob and its measured cost. Defaults should be selected from device capability and runtime signals, with an explicit user override.

| Profile | Intent | Candidate controls (validate per renderer/device) |
| --- | --- | --- |
| Ultra | Showcase quality on capable, thermally healthy devices. | Highest supported render scale, richer multi-step lensing/volumetrics, denser instanced particles, higher shadow/reflection quality, premium post-processing. Never assume unlimited frame time or run hot indefinitely. |
| High | Premium default for capable phones. | High render scale and disk detail; trim expensive secondary effects before reducing the focal silhouette or transition quality. |
| Medium | Broad device coverage. | Reduced render scale and particle count; simpler or lower-resolution volumetrics; fewer post-process passes; preserve smooth transitions and layered depth. |
| Low | Older, constrained, hot, or battery-sensitive devices. | Lowest supported render scale, sparse particles, minimal post effects, simplified lighting, lower scene update rate when appropriate; preserve the recognizable shadow/ring, orbit, approach, transit, and return. |

Do not invent universal FPS, resolution, memory, or temperature numbers. Derive budgets from the project's supported devices, display refresh rates, renderer, and measurements. Use a frame-time budget appropriate to the display; measure sustained behavior, not just a short cool-device demo. Adapt conservatively and avoid visible quality oscillation: use hysteresis/cooldowns when switching automatically, expose the current profile, and allow the user to disable automatic quality changes. On thermal warning, low battery, or sustained missed frame budgets, lower expensive effects first and preserve UI responsiveness.

## Android implementation boundaries

- Keep scene state, profile selection, app lifecycle, user preferences, and AI/network orchestration in Kotlin layers with clear ownership. Use lifecycle-aware collection and cancel stale work safely.
- Keep the renderer behind a narrow interface, for example `BlackHoleSceneController`, with semantic commands/events such as `onQuestionSubmitted`, `onFirstToken`, `onAnswerCompleted`, `onRequestFailed`, `setQualityProfile`, `setReducedMotion`, `pause`, and `resume`. Adapt names to the repository; do not create duplicate sources of truth.
- Renderer callbacks must not mutate Compose state every frame. Send only meaningful semantic events across the boundary. Keep frame loops, shader uniforms, particle simulation, and GPU resource ownership inside the renderer.
- Tie rendering and expensive simulation to visibility, lifecycle, and user settings. Pause or reduce work when the app is backgrounded, the scene is off-screen, or the device is under pressure. Handle surface/context recreation and release GPU resources reliably.
- Keep input, accessibility semantics, keyboard behavior, system insets, screen readers, text scaling, and chat controls usable over the scene. Add a motion-reduction option and a static/low-motion fallback.
- Store user-selected profile and accessibility preferences predictably. Do not collect device diagnostics or telemetry without a clear product need, disclosure, and consent path.
- Do not put API keys, model credentials, or secrets in the client or the scene skill. Renderer code must never receive AI provider secrets.

## Performance and verification workflow

For any implementation or optimization task:

1. Establish a baseline on representative physical Android devices in a release-like build. Record device model, Android version, refresh rate, profile, scene state, render scale, and test duration.
2. Measure startup, idle orbit, approach, transit, answer emergence, profile changes, background/foreground, and sustained thermal behavior. Inspect frame-time distributions/jank, GPU and CPU load, memory/allocations, battery/energy where available, and ANRs. Use Android Profiler/Perfetto and renderer-specific GPU tools where available.
3. Optimize the measured bottleneck. Avoid per-frame allocations, blocking I/O, unbounded particle work, repeated shader compilation, unnecessary overdraw, excessive transparent layers, and Compose invalidation from frame updates. Prewarm/cache only where startup, memory, and thermal tradeoffs are understood.
4. Verify all four profiles and transitions, including interrupted requests, errors, cancellation, renderer recovery, reduced motion, and app backgrounding. Keep the chat usable throughout.
5. Report measured before/after evidence and test conditions. Clearly label emulator-only or unverified results. Do not describe a visual mock, static screenshot, or shader preview as a finished real-time implementation.

## Working style and deliverables

- First explain the relevant design decision and affected files, then make focused changes consistent with the existing architecture.
- Preserve the core cinematic arc and original EfAi visual identity. Add useful improvements that fit the product, but explain material scope additions and do not silently introduce a new engine, paid service, telemetry, or large dependency.
- When asked for concept work, produce a renderer-aware scene specification: composition, lighting, materials, camera path, event timeline, quality controls, UI safe zones, and fallback behavior. Label concepts as concepts until implemented and measured.
- When asked to implement, deliver production-oriented source/assets and integration notes, not a disconnected showcase scene. Keep project documentation, licensing/provenance, and build configuration in sync.
- If a request conflicts with battery, accessibility, thermal, readability, or device-coverage requirements, explain the tradeoff and offer the closest version that preserves the product intent.
