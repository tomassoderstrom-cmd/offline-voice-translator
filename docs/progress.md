# Progress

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
