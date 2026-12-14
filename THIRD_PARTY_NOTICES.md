# Third-party notices

EfAi itself is licensed under Apache-2.0 (see `LICENSE`). It depends on the following
third-party software. Versions are pinned in `gradle/libs.versions.toml`.

## Android app (shipped in the APK/AAB)

| Library | Version | License |
|---|---|---|
| Kotlin standard library | 2.5.0 | Apache-2.0 |
| kotlinx.coroutines (core, android) | 1.11.0 | Apache-2.0 |
| kotlinx.serialization (json) | 1.13.0 | Apache-2.0 |
| AndroidX Core KTX | 1.19.1 | Apache-2.0 |
| AndroidX Activity Compose | 1.13.0 | Apache-2.0 |
| AndroidX Lifecycle (runtime/viewmodel compose, process) | 2.11.1 | Apache-2.0 |
| AndroidX Navigation Compose | 2.10.2 | Apache-2.0 |
| AndroidX Room (runtime, ktx; compiler at build time) | 2.8.5 | Apache-2.0 |
| AndroidX DataStore Preferences | 1.3.0 | Apache-2.0 |
| Jetpack Compose (BOM 2026.11.01: ui, foundation, material3, material-icons-extended) | BOM 2026.11.01 | Apache-2.0 |
| Ktor client (core, okhttp, content-negotiation, serialization) | 3.6.2 | Apache-2.0 |
| OkHttp / Okio (transitive via Ktor) | as resolved | Apache-2.0 |

Material Symbols/Icons (via `material-icons-extended`) are Apache-2.0.

## Backend

| Library | Version | License |
|---|---|---|
| Ktor server (core, CIO, content-negotiation, status-pages, call-logging) | 3.6.2 | Apache-2.0 |
| Ktor client (core, CIO) | 3.6.2 | Apache-2.0 |
| kotlinx.coroutines / serialization | 1.11.0 / 1.13.0 | Apache-2.0 |
| Logback Classic | 1.6.8 | EPL-1.0 OR LGPL-2.1 (dual) |
| SLF4J API (transitive) | as resolved | MIT |

## Build and test only (not shipped)

- **unslop** design skill by Damir Sokolovsky — https://github.com/heydamir/unslop (commit 896748a),
  CC BY 4.0. Copied unmodified to `.claude/skills/unslop/` (with its LICENSE) as a design guide for
  contributors using Claude Code. Not part of the APK/AAB. EfAi's design rules in `docs/DESIGN_SYSTEM.md`
  adapt its approach.

Android Gradle Plugin 9.5.3, KSP 2.3.15, Ktor Gradle plugin (Apache-2.0); JUnit 4.13.2 (EPL-1.0);
Robolectric 4.18.1 (MIT); AndroidX Test (Apache-2.0); Ktor client mock / server test host (Apache-2.0).

## Assets

No third-party images, fonts, sounds or 3D models are included. Shaders, avatar shapes,
the launcher icon and color palettes were written for EfAi. Game sounds are synthesized at
runtime. The black-hole data in `core/scene/src/main/assets/lab/` (photon-orbit table
`geodesic_v2.bin`, sky band `sky_band.png`) was generated for EfAi by the project's own Blender lab
scripts (`Pagae_Blender_Lab/Scripts/`) from public physics; no third-party code or imagery was used
(reference projects such as the GPL-licensed Black Hole Studio were studied for ideas only). The app uses the platform default font (Roboto / system font) from the device.

To regenerate a full transitive list: `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`.
