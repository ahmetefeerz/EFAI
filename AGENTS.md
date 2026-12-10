# AGENTS.md — EfAi

Shared instructions for every coding agent working in this repository.

## Product
EfAi is a Kotlin-first Android AI app: chat, small games and a real-time 3D black-hole scene. Groq is reached only
through the backend proxy (`backend/`, `proxy-vercel/`). See `docs/PRODUCT_SPEC.md`, `docs/ARCHITECTURE.md`,
`docs/DECISIONS.md`.

## Hard rules
- Never put API keys, tokens or signing passwords in the app, source, logs or git. Secrets live only in backend env.
- No telemetry, ads or prompt/answer logging. No paid model routing unless an operator enables it.
- Do not report a test, build, benchmark or device result that was not actually run. Label emulator numbers as
  emulator numbers.
- Commit, push, publish or upload only when the user asks.
- Keep user changes; never delete the upload keystore.

## Build
- `JAVA_HOME` = IntelliJ JBR (no jlink); run Gradle with `--console=plain`.
- Checks: `./gradlew testDebugUnitTest :core:domain:test :shared:protocol:test :backend:test lintDebug`.
- Packages: `assembleRelease bundleRelease` (signing from untracked `keystore.properties` + env passwords).

## Skills
- `.claude/skills/efai-blackhole-cinematics` — scene, shader, camera, graphics profiles.
- `.claude/skills/efai-ascension` — autonomous work loop; log in `docs/AUTONOMOUS_WORK_LOG.md`.
