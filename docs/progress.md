# Progress

## M2: Text-to-speech (done, 2026-12-07)

**What was done**
- sherpa-onnx 1.13.8 added. The build downloads the AAR once into `app/libs/` and checks its sha256.
- `espeak-ng-data` (pronunciation rules for all Piper voices) is a zip in the English pack, now
  version 2. The installer unpacks zips after the checksum passes and rejects entries that
  would land outside the pack.
- `VoiceFiles` finds the model, tokens, speaker number and espeak data for a language and
  gender. `Speaker` keeps the last model loaded, synthesizes on one dedicated thread, and streams
  audio to `AudioPlayer` sentence by sentence. Timings are logged under `PIPE`.
- Settings has "Try the voice": editable English and Spanish sentences with Speak and Stop.
- 29 unit tests pass.

**Bug found on the phone and fixed:** the app aborted on the first Speak. sherpa-onnx's native
code calls the audio callback by its exact signature (`invoke(float[]) -> Integer`), but
Kotlin 2 compiles lambdas to a class that only has `invoke(Object)`. The callback is now a
small named class with the exact method (`SherpaTtsEngine.AudioCallback`).

**Tested on the Xiaomi 11T** (English updated to v2, Spanish reinstalled; downloads had several
network timeouts that retried and resumed on their own)

| Voice | Model load | First audio after load | Speech length |
|---|---:|---:|---:|
| English female (`ljspeech`) | 1.3 s | 229 ms | 3.4 s |
| Spanish female (`sharvard` F) | 1.0 s | 138 ms | 2.6 s |
| English male (`norman`) | 1.7 s | 219 ms | 3.1 s |
| Spanish male (`sharvard` M) | 1.3 s | 134 ms | 2.5 s |

Synthesis keeps pace with playback because writing to the audio buffer blocks, so "synth" time
in the log is close to the speech length and is not a measure of raw speed.

**Listening check:** Tomas listened to all four voices on the phone. Each sounds right and is
the right gender.

**How to test**
1. Install English and Español in Languages.
2. Settings: pick Female, press "Speak English" and "Hablar español". Repeat with Male.
3. `adb logcat -s PIPE` shows load and first-audio times for each.

**Notes for later milestones**
- Loading a voice takes 1-1.8 s, and switching language reloads it. M5 must keep one voice per
  active language loaded, or every turn in a conversation pays this cost.
- An update re-downloads the whole pack (English v1 to v2 fetched all 207 MB, not just the
  9 MB espeak zip). Reusing files whose sha256 did not change would fix it.
- APK size: arm64 native libraries are 32 MB, x86_64 36 MB. An arm64-only build is about 73 MB
  before translate-kit is added in M3, close to the 80 MB target. Release builds should be arm64 only.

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
