# Offline Voice Translator (Android) — Build Plan

## 1. Product spec

**Core use case:** Two people talk face to face, each in their own language (v1: English ↔ Spanish). The app listens, shows live captions while the person is still speaking, translates, and speaks the translation aloud. Everything runs on the phone, offline.

**Must have**
- Two-person conversation mode, English ↔ Spanish.
- Live captions: the speaker's words appear on screen while they talk (streaming speech recognition).
- Automatic translation and spoken output in the other language.
- Language packs: pick a language from a list, tap Install, and it's ready. Delete it with one tap, which frees the storage.
- Simple, friendly UI.
- Low latency. Target: under 1.5 s from end of speech to start of spoken translation.

**Not in v1:** cloud APIs, accounts, analytics, iOS, text-photo (OCR) translation, Bluetooth multi-device mode.

**Target device:** arm64 Android, Android 10+ (API 29), 6 GB RAM recommended.

## 2. Architecture

```
Mic ─► VAD/endpointing ─► Streaming ASR (per language) ─► partial text ─► live caption
                                      │
                                   final text
                                      ▼
                          Bergamot MT (xx→en→yy, English is the hub)
                                      ▼
                          Piper TTS (sherpa-onnx) ─► speaker
```

| Stage | Engine | Why |
|---|---|---|
| Speech recognition | sherpa-onnx **streaming Zipformer** models (e.g. `sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06`, `...-es-kroko-2025-08-06`) | True streaming, so partial text appears as you speak. Whisper is not streaming. |
| End of speech | Silero VAD in sherpa-onnx (the built-in endpoint rules were too slow with the Kroko models, see M4 in `docs/progress.md`) | Decides when an utterance is finished. |
| Translation | Mozilla **Bergamot** (Firefox Translations models), via native bindings | Small, fast on CPU, open source. Models are one-way and mostly to/from English. |
| Text-to-speech | **Piper** voices via sherpa-onnx | Natural, fast, many languages. |
| UI | Kotlin + Jetpack Compose, Material 3 | Native, best fit for Claude Code. |

### Key design decisions

1. **English is the hub.** It is always installed. Every other language pack contains xx→en and en→xx models. Non-English pairs (e.g. es↔sv) chain two models: slower, but they still work. *Any pair (decided 2026-12-08):* either person can speak any installed language, English included. The English pack stays installed even when neither speaks it: it also holds the pause detector, the language detector and the voices' espeak data. A pivot step costs about 0.05-0.15 s, measured on the phone.
2. **Who is speaking (v1): split-screen, tap your side.** The screen is split in two. The top half is rotated 180° for the person across the table. Each half has a large mic button in that person's language. This removes language-detection errors and the latency they would add.
   *v2 option:* "auto mode" runs both streaming recognizers in parallel and keeps the one with higher confidence. Build it only after v1 works.
   *Turn-taking (decided 2026-12-07):* once a conversation starts, the mic stays on between sentences. After each translation it listens in the other person's language, since they usually answer. If the same person goes on, they tap their side to switch back. The mic turns off after the silence timeout in Settings (default 10 s). Chosen for latency: nobody has to tap between turns, and no words are lost while a mic starts.
3. **Half-duplex audio.** The mic is muted while the translation is playing, so the app doesn't transcribe its own voice.
4. **Live translated captions.** Partial ASR text is re-translated about every 500 ms and shown on the listener's half. Bergamot is fast enough for this. The final translation replaces the partial one when the utterance ends.
5. **Nothing heavy in the APK.** All models are downloaded into the app's internal storage (`filesDir/packs/<lang>/`). Target APK size is under 80 MB.

### Language pack format

Packs are listed in a catalog file (`catalog.json`) hosted in the repo (GitHub raw URL). Each entry looks like this:

```json
{
  "lang": "es",
  "name": "Español",
  "version": 1,
  "components": {
    "asr":        [ { "name": "encoder.onnx", "url": "...", "sha256": "...", "bytes": 0 }, ... ],
    "mt_to_en":   [ { "name": "model.esen.intgemm.alphas.bin", "url": "...", "sha256": "...", "bytes": 0 }, ... ],
    "mt_from_en": [ ... ],
    "tts":        [ ... ]
  }
}
```

Each component is a list of individual files, not an archive, so every file has its own checksum and no unpacking library is needed (decided in M0, see `docs/models.md`).

A file may also carry `"mirrors": ["https://...", ...]`: backup copies of the same file, tried in order when the main `url` is down, cuts off or serves the wrong bytes. Every copy must match the same sha256. (Added after M6; a GitHub Releases mirror is planned.)

*Shared models and typed languages (decided 2026-12-08):*
- A catalog may also have a `"shared"` list: models several packs use, in the same format as a
  pack. A pack lists the ones it uses in `"needs"`. The first language that needs a shared model
  downloads it (same checks, same temp folder → rename); deleting the last language that needs
  it deletes it too. The Parakeet recognizer (670 MB, 25 European languages) is the only one so
  far, so Swedish, Italian, Dutch and the other Parakeet languages download it once.
- `"recognizer"` says how a pack hears: `"streaming"` (default), `"per_sentence"` (Parakeet) or
  `"none"`. A `"none"` language has translation and a voice but no offline recognizer: its
  speaker types (a Write button on their half) and the other person still hears it spoken.
- A pack may have one voice; it is then used for both the female and the male setting.

The app looks for the catalog at the GitHub raw URL, then jsDelivr (the same repository file through another network), then the copy saved on the phone, then a copy built into the APK at build time. When copies differ, the one with the highest pack versions wins.

Install steps: download each file with progress shown into a temp folder, check its sha256, then move the folder into place as one step and write `installed.json`. Delete means removing the language folder and updating `installed.json`. English can't be deleted.

Measured in M0 (with both voices): English 198 MB, Spanish 306 MB. See `docs/models.md`.

## 3. Milestones

Each milestone ends with something to test on a real phone. Don't start the next milestone until the current one passes.

### M0 — Spike and verify (no app yet)
- Confirm each model exists, check its size and license, and get its download URL: streaming Zipformer en/es, Bergamot en→es and es→en, Piper en_US and es_ES/es_MX voices.
- Decide how to run Bergamot on Android. Options: (a) bergamot-translator C++ built with the NDK plus JNI, or (b) Rust bindings, as in davidv's `offline-translator` (Codeberg, GPL-3.0). Pick the simplest one that builds.
- **Done when:** `docs/models.md` lists every model with URL, size, license and sha256, and the Bergamot approach has been chosen.

### M1 — Skeleton and pack manager
- Compose app, navigation (Conversation / Languages / Settings), `catalog.json`.
- Languages screen: list of languages, each with size, Install (with progress), and Delete.
- WorkManager-based downloads that resume and survive the app being closed.
- **Done when:** the Spanish pack installs, survives an app restart, and deleting it frees the storage (check in Android settings).

### M2 — Text-to-speech
- sherpa-onnx AAR dependency, Piper voice loaded from the installed pack.
- Female or male voice, chosen with one switch in Settings that applies to every language. Each pack includes both voices, so switching works offline (pulled forward from M6). *Changed 2026-12-08:* each person picks the voice that speaks their own words ("My voice" and "The other person's voice").
- **Done when:** a test screen speaks typed text in English and in Spanish, in both the female and the male voice.

### M3 — Translation
- Bergamot running on the device through the approach chosen in M0.
- **Done when:** typed English shows the Spanish translation and vice versa, in under 300 ms for one sentence. Log the timings.

### M4 — Streaming speech recognition
- Streaming Zipformer with partial results and endpoint detection.
- Mic permission handling.
- **Done when:** while you speak English or Spanish, words appear live, and the final text is committed after a pause.

### M5 — Full conversation pipeline
- Split-screen conversation UI, tap-your-side mic, the full chain, half-duplex muting.
- The mic stays on and switches language after each translation (decision 2).
- Live translated captions on the listener's side.
- Timing log for each stage.
- **Done when:** a real two-person English↔Spanish exchange works, and the median time from end of speech to start of spoken translation is under 1.5 s.

### M6 — Polish
- Conversation history (scrollable, both languages), large-text mode, playback speed.
- Clear error states: no pack installed, out of storage, low RAM.
- **Done when:** someone who has never seen the app can use it without help.

### M7 — Automatic language detection (done 2026-12-07)
Why: the app assumes the other person speaks next. When the same person carries on, or someone nearby speaks another language, the wrong recognizer hears it and writes sound-alike nonsense ("ghost text"), which then gets translated. Decided 2026-12-07 instead of running both recognizers in parallel: that doubles the CPU load, and these recognizers give no reliable confidence score to choose between results.

- **Model:** Whisper tiny (multilingual, MIT license) through sherpa-onnx's `SpokenLanguageIdentification`, which is already in our pinned AAR 1.13.8, so no new library. It goes in the English pack as a new `lid` component (English pack version goes up), 103 MB.
- **Flow (revised after the spike, see `docs/progress.md`):** captions start at once in the expected language, as before. The listener keeps the sentence's audio and checks its language after 1.5 s of speech, again each time 1.5 s more has been heard, and once more when the speaker stops, on all of it. One early check is not enough: at 1.5 s, 1 in 10 Spanish starts was taken for English; from 3 s on, none was.
  - If a check names the other conversation language, the kept audio is handed to that language's recognizer, which catches up and carries on. The sentence belongs to that language's side, whatever the turn order.
  - Close neighbours count as the nearest conversation language: Portuguese, Galician, Catalan and Italian count as Spanish. Short Spanish was often named Portuguese; Swedish never was.
  - Speech under 1.5 s ("Sí", "OK") is too short to judge and goes to the expected side, as today.
  - ~~If the final check on 2 s or more of speech names neither language, the sentence is dropped.~~ Removed 2026-12-08: on real voices Whisper tiny named a wrong language (Greek, Chinese, Latin) for 19 real sentences in about 13 minutes. A sentence it can't place now stays in the language it was heard in.
- **Turn order stops mattering:** the same person can speak twice in a row. Tapping a side still forces that language (manual override). A Settings switch, *Detect language automatically* (on by default), turns detection off and brings back the old turn-taking.
- **Latency:** captions start at once. A late switch makes the other recognizer catch up on the kept audio. The final check runs after the pause, so it adds its run time (0.2-0.5 s) to each sentence; measure, and overlap it with the pause if needed.
- **Spike (done):** Whisper tiny, 2 threads, 0.13-0.48 s per check on the Xiaomi 11T. Whisper base was no better and 2-3x slower. The English pack grows by 103 MB.
- **Done when:** two people talk in any order for 20 turns, including the same person twice in a row, and every turn of 2 s or more lands on the right side. Swedish sentences are mostly (not always) kept out. The median from end of speech to translation stays at most 1.5 s (Short pause setting).

### M8 (optional) — More languages and release
- Add packs for Swedish, French and German. French and German are in the catalog, with an
  Add language list and a chooser for each person's language (any pair, with a swap button;
  added 2026-12-08). Swedish has no streaming recognizer, so it uses the Risks fallback: Parakeet, run once
  after each sentence (spike and choice in `docs/models.md`, added 2026-12-08). Turkish has no
  recognizer good enough yet.
- 2026-12-08: 15 more spoken languages through the shared Parakeet model (cs da el fi hu it lt
  lv nl pl pt ro sk sl uk) and 8 typed languages (ar ca fa hi id is tr vi), all in the Add
  language list. Not on the list: Serbian (its only voice is Sorbian), Bulgarian and Estonian
  (no voice).
- Release APK on GitHub Releases (also a mirror for pack files, see Language pack format).

## 4. Risks

| Risk | Mitigation |
|---|---|
| Building Bergamot for Android is hard (NDK/Rust) | Handle it in M0, before any UI work. Reuse davidv's proven approach. |
| Streaming ASR quality for some languages | Fallback: a non-streaming model run after each VAD pause, for languages without a good streaming model. Captions then appear per sentence rather than per word. Swedish uses Parakeet TDT 0.6B v3 (Whisper was too slow or too inaccurate, see `docs/models.md`). |
| RAM: ASR + MT + TTS loaded at once | Use int8 models. Load only the two active languages. Measure in M5. |
| Echo / the app hearing itself | Half-duplex mute during playback. |
| Model licenses | Recorded in `docs/models.md` (M0). The app is GPL-3.0 because sherpa-onnx 1.13.8 includes espeak-ng (GPL-3.0). |
