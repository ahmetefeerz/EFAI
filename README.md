# EfAi

An open-source Android AI assistant written in Kotlin, built around a real-time, ray-marched black hole. You can chat with an LLM, turn answers into interactive objects (plans, quizzes, flashcards, idea boards, story cards), browse past conversations as a galaxy map and play offline mini-games.

> Türkçe dokümantasyon: [README.tr.md](README.tr.md)

| Home | Wormhole transition | Answer with follow-ups | Universe map |
|---|---|---|---|
| ![Home](docs/screenshots/03-home.png) | ![Wormhole](docs/screenshots/07-wormhole.png) | ![Answer](docs/screenshots/09-answer-continuations.png) | ![Universe](docs/screenshots/11-universe-map.png) |

Screenshots are from the real app running on an Android emulator (API 36, Pixel 7 profile). In screenshots 06–10 the backend pointed at a local OpenAI-compatible test server, so that answer text did not come from a real model. Emulator performance does not represent a physical phone; see [docs/QUALITY_REPORT.md](docs/QUALITY_REPORT.md).

## Key features

- **Real-time black hole (OpenGL ES 3):** ray-marched gravitational lensing, photon ring, Doppler-beamed accretion disk, flow-field particles and bloom. If GLES3 initialisation fails, the app falls back to a 2D scene and chat keeps working.
- **Chat-driven camera states:** `IDLE_ORBIT → QUESTION_RECEIVED → GRAVITATIONAL_APPROACH → WORMHOLE_TRANSIT → ANSWER_EMERGENCE → NEW_ORBIT`, with deterministic exits for cancel, error and skip, plus a reduced-motion mode.
- **Graphics profiles:** Auto / Ultra / High / Medium / Low, switchable at runtime. Auto adapts to frame time, thermal state and battery saver, with hysteresis.
- **Chat:** streaming responses (SSE), stop, retry, copy, share, rename, pin, archive, delete and Markdown export. A Fast/Deep preference and follow-up actions (*Explain*, *Shorter*, *Example*, *Make it a task*, *Make a mini game*, *Save as planet*).
- **Structured answers:** model output is schema-validated and rendered with native components. The app never executes model-generated code or shaders.
- **Voice:** speech input; optional Azure neural voices through the backend, falling back to on-device TTS.
- **Customisation:** four original avatar families, black-hole palettes, nine app themes that also set the mood of the sky (docs/DESIGN_SYSTEM.md), particle density.
- **Offline games:** flight, platformer, three-lane runner, reflex and pattern puzzles, and a quiz generated from chat or built-in content. No ads, energy systems or streak pressure.
- **Privacy:** chat content is encrypted per field with AES-256-GCM (Android Keystore) and excluded from backups. No analytics or ad SDKs. One action deletes all data.

## Architecture

```
┌──────────────────────── Android (Kotlin) ────────────────────────┐
│ app ── navigation, SceneCoordinator, MainActivity                │
│ feature:home / chat / universe / games / avatar / settings       │
│          (Jetpack Compose, MVVM)                                 │
│ core:designsystem ── theme, components, all strings (strings.xml)│
│ core:data ── Room (encrypted fields), DataStore, Ktor SSE client │
│ core:scene ── GLES3 renderer on its own render thread            │
│ core:domain ── pure Kotlin: models, cinematic state machine,     │
│                quality manager, game rules, validators           │
│ shared:protocol ── client ↔ backend JSON contract                │
└──────────────────────────────┬───────────────────────────────────┘
                               │ HTTPS, anonymous session token, SSE
┌──────────────────────────────▼───────────────────────────────────┐
│ backend (Ktor) ── sessions, rate limiting, model allowlist,      │
│                   role-based model router, fallback, error       │
│                   mapping, log redaction                         │
│ proxy-vercel ── serverless deployment of the same proxy          │
└──────────────────────────────┬───────────────────────────────────┘
                               │ GROQ_API_KEY (server environment only)
                            Groq API
```

The API key never ships in the APK. Model IDs live in server configuration (`MODELS_FAST`, `MODELS_DEEP`, `MODELS_STRUCTURED`, `MODELS_FALLBACK`), and paid models stay disabled unless `ALLOW_PAID_MODELS=true`.

More detail: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/DECISIONS.md](docs/DECISIONS.md), [docs/BLACK_HOLE_MODEL.md](docs/BLACK_HOLE_MODEL.md), [docs/PRIVACY_DATA_MAP.md](docs/PRIVACY_DATA_MAP.md).

## Tech stack

| Component | Version | License |
|---|---|---|
| Kotlin | 2.5.0 | Apache-2.0 |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 |
| Jetpack Compose BOM / Material 3 | 2026.11.01 | Apache-2.0 |
| Room / DataStore | 2.8.5 / 1.3.0 | Apache-2.0 |
| Ktor (client and server) | 3.6.2 | Apache-2.0 |
| kotlinx.coroutines / serialization | 1.11.0 / 1.13.0 | Apache-2.0 |
| OpenGL ES 3.0 | platform | — |

Full list: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Getting started

**Requirements:** JDK 17+, Android SDK platform `android-37.2` (compileSdk), build-tools 36+. The app targets minSdk 26 and targetSdk 36.

1. Clone the repository and open the root folder in Android Studio.
2. Start the backend locally:

   ```bash
   cp backend/.env.example backend/.env    # put real values only in this file
   set -a; . backend/.env; set +a
   ./gradlew -Pefai.jvmOnly=true :backend:run
   curl http://localhost:8080/health
   ```

   Or with Docker: `docker build -f backend/Dockerfile -t efai-backend . && docker run --rm -p 8080:8080 --env-file backend/.env efai-backend`

3. Run the `app` configuration. Debug builds connect to `http://10.0.2.2:8080` (the host machine from the emulator).

To use your own server, build with `-Pefai.backendUrl=https://your-server`, or change it in **Settings → Connection**.

## Testing and builds

```bash
./gradlew test                              # JVM unit tests + Robolectric flow tests
./gradlew lintDebug                         # Android lint
./gradlew -Pefai.jvmOnly=true :backend:test # backend tests
./gradlew :app:assembleRelease :app:bundleRelease
```

Release signing reads a `keystore.properties` file that is not committed. Without it, release outputs are unsigned. See [docs/RELEASE_GUIDE.md](docs/RELEASE_GUIDE.md). Measured results and items that were not measured are in [docs/QUALITY_REPORT.md](docs/QUALITY_REPORT.md).

## Downloads

Prebuilt APK and AAB packages are on the [Releases](https://github.com/ahmetefeerz/EFAI/releases) page.

## Development process

EfAi was built with AI-assisted development. Commits made with Claude carry a `Co-Authored-By` trailer, and the agent instructions used in the project are in [AGENTS.md](AGENTS.md).

## Contributing and license

See [CONTRIBUTING.md](CONTRIBUTING.md), [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) and [SECURITY.md](SECURITY.md). Licensed under **Apache-2.0**.
