# Progress

## Voice choice (added before M2, 2026-12-07)

- Every pack now has a female and a male voice. English: `ljspeech` (female) and `norman`
  (male). Spanish: `sharvard`, one model with a male and a female speaker (replaces `davefx`).
- `catalog.json` lists them in a new `voices` field; older app versions ignore it.
- An installed pack keeps a copy of its catalog entry as `pack.json`, so M2 can find the voice
  files even if the catalog changes later.
- Settings has one Female / Male switch for every language (default Female), saved between runs.
- Pack sizes: English 198 MB, Spanish 306 MB.
- License note: `sharvard`, like every ready-made Spanish voice, was fine-tuned from `lessac`
  (research-only data). Accepted for now; details in `docs/models.md`.
- Not yet heard: the voices are first played in M2. Check there that "female" and "male" sound right.
- Tested on the Xiaomi 11T: the English pack (198 MB, first English install) installed with
  both voices and `pack.json`. Choosing Male survived an app restart (saved value checked).

## M1: Skeleton and pack manager (done, 2026-12-07)

**What was done**
- Compose app with three tabs: Conversation and Settings (placeholders), and Languages.
- Languages screen: each pack shows its size and Install, a progress bar with Cancel, or Delete
  (with a confirmation). English shows "always needed" and has no Delete.
- `catalog.json` lives in the GitHub repo
  (`tomassoderstrom-cmd/offline-voice-translator`) and is rebuilt with `tools/make_catalog.py`.
  The app saves the last copy it downloaded, so the list still shows offline.
- Downloads run in a WorkManager job with a notification, resume after interruptions, check
  every file's sha256, and install with one folder rename. Errors shown: not enough storage,
  damaged download, no internet.
- Approved new libraries: Navigation Compose, lifecycle-viewmodel-compose,
  kotlinx-serialization-json; JUnit 4 and coroutines-test for tests.
- 17 unit tests (`./gradlew test`) cover catalog checks, install, resume, checksum failure,
  cancel, delete, out-of-storage and version updates.

**Tested on the Xiaomi 11T**
- Spanish (293 MB) installed with the app in the background. A network timeout halfway caused
  an automatic retry, which resumed and finished. All 12 files matched their checksums on the phone.
- After a forced restart, Spanish still showed as installed.
- Delete: app data went from 286 MB to 0.6 MB, and free space on the phone grew by 286 MB.
- Cancel during a download removed the partial files.

**Known limits**
- A retry that starts while the app is in the background has no notification (Android 12+
  rule), so the system may pause it; it resumes later from where it stopped.
- English was not installed in this test; it uses the same code path.
- The compile SDK is 37.2 and targetSdk 37 (required by current AndroidX). The phone runs
  Android 14, so Android 15+ behavior is untested.

**How to test**
1. `./gradlew installDebug`, open the app, go to Languages.
2. Install Español, press Home, and watch the notification.
3. When done, close the app from recents, reopen: Español shows "Installed".
4. Delete it, then check Settings > Apps > Voice Translator > Storage.

## M0: Spike and verify (done, 2026-12-07)

**What was done**
- Renamed `CLAUDE_2.md` to `CLAUDE.md` and `PLAN_1.md` to `PLAN.md`.
- Wrote `docs/models.md`: every model's URL, size, sha256 and license, plus download size per language.
- Decisions approved: translate-kit (prebuilt Bergamot library), sherpa-onnx pinned at 1.13.8,
  app license GPL-3.0 (added `LICENSE`), catalog components are lists of individual files
  (`PLAN.md` updated).
- Ran a throwaway spike app on a Xiaomi 11T: translate-kit loaded the English to Spanish model
  in 151 ms and translated a sentence in 57 ms (median), 119 ms at worst. Target is 300 ms.

**Notes for later milestones**
- The spike was built with Gradle 9.9.3, AGP 9.5.3 and compileSdk 36, using Android Studio's
  bundled Java 21.
- On this Xiaomi phone, "Install via USB" must be on in Developer options for `installDebug`.
- Spanish to English was not timed. Do that in M3.

**How to check**
- Open `docs/models.md` and follow any link; the file size shown should match the table.
- The spike app "MT spike" (`spike.mt`) is still installed on the phone. Opening it repeats the
  test and shows the results on screen. Uninstall it with `adb uninstall spike.mt`.
