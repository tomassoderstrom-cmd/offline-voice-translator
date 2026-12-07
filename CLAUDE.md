# CLAUDE.md — Offline Voice Translator

Read `PLAN.md` first. It is the source of truth for scope, architecture and milestones.

## Context
- Owner: Tomas. A developer building foundational skills, so explain non-obvious decisions briefly in commit messages and summaries.
- Personal-use app, published free on GitHub. No cloud services, no analytics, no accounts. Everything runs offline after language packs are downloaded.

## Stack
- Kotlin, Jetpack Compose, Material 3. Single-activity app.
- Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`).
- minSdk 29, targetSdk latest stable, arm64-v8a only (plus x86_64 for the emulator).
- sherpa-onnx (AAR) for streaming ASR, VAD and Piper TTS.
- Bergamot for translation, using the approach chosen in M0 (see `docs/models.md`).
- WorkManager for downloads. Coroutines and Flow for everything asynchronous. No RxJava.

## Project structure
```
app/src/main/java/.../
  ui/          conversation/, languages/, settings/, theme/
  pipeline/    AsrEngine, TranslationEngine, TtsEngine, ConversationPipeline
  packs/       Catalog, PackManager, PackDownloadWorker, InstalledPacks
  audio/       MicRecorder, AudioPlayer (half-duplex coordination)
```
- Each engine sits behind an interface so it can be swapped or faked in tests.

## Rules
1. **Work one milestone at a time.** Don't start the next milestone until the current one's "Done when" check has been demonstrated. At the end of each milestone, write what was done and how to test it in `docs/progress.md`.
2. **Never bundle model files in the APK or commit them to git.** Models live in `filesDir/packs/<lang>/` and are downloaded from `catalog.json`. Add `*.onnx`, `*.bin` and `*.intgemm*` to `.gitignore`.
3. **Check the sha256 of every download.** Install with temp folder → rename. Never leave a half-installed pack.
4. **No inference on the main thread.** ASR, MT and TTS run on dedicated dispatchers.
5. **Measure latency.** Log the time of each pipeline stage with the tag `PIPE`. Report the numbers when M3 and M5 are finished.
6. **Ask before** adding a dependency that isn't listed above, changing the license, or changing the architecture in PLAN.md.
7. **Keep it buildable.** After every change, `./gradlew assembleDebug` must pass. Run unit tests with `./gradlew test`.
8. Hard parts (native builds, JNI) get a minimal standalone spike first, then integration.

## Commands
- Build: `./gradlew assembleDebug`
- Install on phone: `./gradlew installDebug` (phone connected over USB or wireless adb)
- Logs: `adb logcat -s PIPE PackManager`

## Definition of done (per feature)
The feature builds, works on a real device, handles errors (no pack installed, no storage, permission denied), and `docs/progress.md` has been updated.
