# Progress

## M8: 23 more languages, typing, a voice per person (2026-12-08)

**What was done**
- **Shared Parakeet model.** `catalog.json` has a `"shared"` list; a pack names what it uses in
  `"needs"`. The worker installs a missing or older shared model before the pack itself, with
  one progress bar for both, and the same checksum and temp-folder rules. Deleting the last
  language that needs it deletes it too. Two Parakeet languages share one loaded recognizer, so
  Swedish with Italian costs no extra memory for recognition.
- **Swedish v2** no longer carries Parakeet itself. On a phone that has Swedish v1, the update
  copies the model from the old Swedish folder (matching checksums) instead of downloading
  670 MB again, then downloads only what changed.
- **15 spoken languages** through Parakeet: cs da el fi hu it lt lv nl pl pt ro sk sl uk.
- **8 typed languages** (no offline recognizer): ar ca fa hi id is tr vi. Their half shows a
  Write button; typed text is translated and spoken to the other person, and the microphone
  only listens for the side that can be heard. The Add language list marks them "typed, not
  spoken".
- **A voice per person.** Settings has "My voice" and "The other person's voice"; each picks
  female or male for the words that person says. A language with one voice uses it for both.
- Screen texts for every new language (in `MoreSideTexts.kt`, written by Claude, not checked
  by native speakers).
- Voices, licenses and measured genders: `docs/models.md`, "More languages".
- Tests: shared model install, reuse from another pack, and deletion; a pack needing a missing
  shared model is refused; typed sentences start and join a conversation; each side speaks
  with its own voice; one-voice fallback. All tests pass and `assembleDebug` builds.

**Tested on the phone (Xiaomi 11T)**
- Svenska showed Update. Tapping it installed `parakeet-v3` and Swedish v2 in 5 seconds with
  nothing downloaded: the model and the unchanged translation and voice files were copied from
  the old Swedish folder. Swedish keeps showing 842 MB (its share of Parakeet included).
- Speak then loaded `parakeet-v3-v1-asr` from the shared folder (4.4 s) and both Swedish
  translation models.

**Not tested on the phone yet**
- None of the 23 new languages has been downloaded or heard on a real device.
- Voices to check by ear (pitch between male and female): `cs jirka`, `it riccardo`,
  `nl nathalie`, `pt faber`, `is bui`.

**How to test**
1. `./gradlew installDebug`. Languages shows Svenska with an update: it should take seconds
   (copy), not a 670 MB download. Then add Italiano: only about 165 MB downloads.
2. Pick Svenska ↔ Italiano and talk: both sides are recognized after each sentence.
3. Add Türkçe and pick it for the other person: their half has a Write button; typed Turkish
   is spoken in Swedish, and Swedish speech is spoken in Turkish.
4. Settings: set My voice to Male and The other person's voice to Female, and check each side.
5. Delete Svenska and Italiano: the Parakeet folder is removed with the last one
   (`adb shell run-as app.voicetranslator ls files/packs`).

## M8: Any language pair (2026-12-08)

**Tested on the phone (Xiaomi 11T)**
- Chose Svenska under the owner's picker ("I speak"); the bottom half switched to Swedish, the
  top stayed German. Demo conversation sv↔de (1.2 s pause setting), four turns, all translated
  through English (`mt sv->de steps=2`):
  - translating a finished sentence (both steps): 42-68 ms; the `mt=` stage 54-199 ms;
  - end of speech to spoken translation: 1.74-2.71 s (the first turn includes
    the voice's warm-up). Swedish alone with English was 2.0-2.2 s, so the extra step is lost in
    the noise;
  - English speech recognition was never loaded; memory with Swedish and German: 1.84 GB
    (`dumpsys meminfo`), against 1.68 GB for English and Swedish.
- The swap button traded the halves and kept the history, each sentence moved to the side that
  speaks its language. The choice survives an app restart. The phone was left on English ↔ Deutsch.
- Quality drops with two models in a row and with Parakeet's mistakes: "Han är två gator från och
  med vänster" for "Er ist zwei Straßen von hier, auf der linken Seite", and "ein Auto" for
  "en bilje[tt]".

**What was done**
- `AppSettings` stores the owner's language too (`my_language`, default English, so older
  installs are unchanged). `TranslatorApp.chooseLanguage(side, lang)` and `swapLanguages()`;
  picking the language the other side speaks swaps the two.
- `ConversationPipeline.setLanguages(pair)`: a swap keeps the history (turns change side), any
  other change clears it; both sides can't speak the same language.
- The middle bar shows both languages (each opens a picker, "I speak" / "The other person
  speaks") with ⇅ between them. The pickers list every installed language, English included.
- The setup card downloads English as well when neither person speaks it, since it holds the
  pause detector, the language detector and the voices' espeak data.
- The low-memory warning asks for 1.7 GB when either language is per-sentence.
- The debug demo has the question and answers in every language it knows (en, es, de, fr, sv)
  and runs for any pair of them.
- Tests: swap keeps the history; a pair without English listens in the right language, frees
  English recognition and translates; the same language on both sides is refused; a pair
  without English keeps its translation models loaded. 159 tests pass.

**How to test**
1. On the Conversation screen, tap the right-hand language (yours) and pick Svenska.
2. Tap Demo (debug build): the phone asks in Swedish and answers in German.
3. `adb logcat -s PIPE` shows `mt sv->de ... steps=2` and the `turn` lines with timings.
4. Tap ⇅: the halves trade languages and the history follows.

**Fix after Tomas's test: sentences were thrown away.** Spanish (and Swedish, German, English)
sentences were written out, then removed with "That was not Español or English, so it was not
translated". The phone's log showed 19 such sentences in about 13 minutes. Whisper tiny named
languages that were not spoken at all: Greek, Chinese, Latin, Bengali, Tagalog, and once
Swedish for Spanish. Almost every one was named wrong on every check, so no stricter rule could
have saved them. The M7 rule "a sentence of 2 s or more in neither language is dropped" came from
a spike on clean recordings; on real voices it does more harm than good, so it is gone. A
sentence the detector can't place now stays in the language the app was listening for and is
translated. Detection still moves a sentence to the other person when it names their language.
The cost: speech in a third language (a TV, a passer-by) is translated as if it were one of the
two. Test: `ListenerTest.aSentenceTheDetectorCannotPlaceStaysWithTheExpectedLanguage`.
Tested by Tomas on the phone with real voices (2026-12-08): works.

**Not done yet:** the owner's own texts (Stop, History, notices, the setup card) are still in
English whatever the owner speaks.

## M8: Swedish (2026-12-08)

**Tested on the phone (Xiaomi 11T)**
- The pack was copied over USB instead of downloaded (the phone was on mobile data, and the
  pack is 842 MB): every file's sha256 was checked against `catalog.json` first. The in-app
  download is the same code that installed German.
- The chooser lists Svenska; the Swedish half reads "Tryck på Tala för att börja".
- Demo conversation, twice (1.2 s pause setting): both Swedish answers recognized word for word
  ("Den ligger två gator härifrån till vänster."). Recognizing a Swedish sentence after the
  pause took 0.47-0.59 s, against 0.08-0.39 s for English. End of speech to spoken translation:
  Swedish 2.0-2.2 s, English 1.7-2.3 s.
- While Swedish is spoken both halves show "…", and the Swedish speaker gets the Översätt button.
- Language detection named every Swedish sentence `sv` from 1.5 s on.
- Both voices play: male (nst) in the demo, female (lisa) in Settings, *Try the voice*.
- Memory with English and Swedish loaded: 1.68 GB (`dumpsys meminfo`), against 1.10 GB for
  English and Spanish.

**What was done**
- **Per-sentence recognition:** a pack can say `"recognizer": "per_sentence"` (default
  `streaming`; kept in `pack.json`). `SentenceAsrEngine` runs Parakeet TDT 0.6B v3 once per
  sentence, when the listener finishes it after the pause or the Translate button. Until then
  its text is "…". No change to the listener's design: it is another `AsrEngine`.
- **Catalog:** Swedish pack (842 MB): Parakeet, Mozilla sv↔en 1.0, voices lisa (female) and
  nst (male). Sources and licenses in `docs/models.md`.
- A partial that comes to nothing (the model finds no words) is taken back from the screen.
- Language detection counts Norwegian and Danish as Swedish (not measured yet).
- Swedish screen texts and demo answers, and a Swedish sample in *Try the voice*.
- The low-memory warning asks for 1.7 GB free when the other language is per-sentence.
- 155 unit tests pass.

**Not yet:** a real two-person test with Swedish through the mic. The download of the full pack in
the app. Mozilla's sv→en model turned "50 kronor" into "$50". No in-app credits page yet
(Parakeet is CC BY 4.0, like the Spanish and French voices). An older app version that reads the
new catalog would offer Svenska but could not use it.

**How to test**
1. `./gradlew installDebug`. Conversation: tap the language button, *Add a language*, Svenska
   (842 MB; use Wi-Fi).
2. Tap Speak and talk English; let someone answer in Swedish. Their words appear after each
   sentence; "…" shows while they speak.
3. `adb logcat -s PIPE`: `asr final lang=sv … finish=` is the time the Swedish sentence took.

## Spike: Swedish and Turkish with a per-sentence recognizer (2026-12-07)

**Question:** can Swedish and Turkish, which have no streaming recognizer, use one that runs
once per sentence after the pause, at most about 1.5 s slower than the streaming languages?

**Setup:** a throwaway app (`spike.asr`, outside the repo, not committed) ran 6 models on the
Xiaomi 11T with 25 Swedish and 25 Turkish FLEURS sentences (4.4-9.8 s) and 2-4 s cuts of them.
Full tables, sizes, licenses and checksums: "Swedish and Turkish" in `docs/models.md`.

**Result**
- **Swedish: go, with Parakeet TDT 0.6B v3.** 20 % word errors (the best), 0.4-0.7 s for 2-5 s
  sentences, 1.1 s median for 7.6 s ones. Costs 670 MB and about 1 GB of memory; runs on our
  pinned sherpa-onnx 1.13.8.
- **Turkish: no-go for now.** Whisper small is accurate enough (25 %) but takes 5.6 s per
  sentence; Omnilingual 300M is faster (0.3 s per second of speech) but gets 33 % of the words
  wrong. Whisper tiny and base are both too inaccurate for either language (49-89 %).
- Fits the current `AsrStream` interface: no architecture change. Captions for Swedish would
  appear per sentence.

**Not yet tested:** real voices through the mic, memory with English and Swedish loaded
together, and whether language detection keeps Norwegian and Danish on the Swedish side.

**Uninstall the spike app:** `adb uninstall spike.asr` (it also holds about 2 GB of test models).

## M8: Add language, German and French (2026-12-07)

**Tested on the phone (Xiaomi 11T)**
- Chose Deutsch under *Add a language*: the setup card showed the download (271 MB, over
  mobile data with timeouts; the retries carried on until it was done) and then the German
  half ("Tippen Sie auf Sprechen…").
- Demo conversation in German (the debug Demo now has German and French answers): German
  recognized word for word, language detection said `de` from 1.5 s on, end of speech to
  translation 1.56-1.69 s (1.2 s pause setting), the same as Spanish.
- Switching back to Español freed every German model (`asr freed [de]`, `mt freed […]`,
  `tts freed [de]`); memory with en+es loaded: 1.10 GB, as in M6.
- Languages screen: English, Español, Deutsch installed; *Add language* offers Français.

**What was done**
- **Catalog:** German (271 MB) and French (222 MB) packs: Kroko recognition, Mozilla
  translation both ways, a female and a male voice (sources and licenses in `docs/models.md`).
  `tools/make_catalog.py` now copies a pack whose version did not change from the current
  `catalog.json`, so a rebuild never moves the pinned links of installed packs.
- **The other person's language is a setting** (Spanish by default). On the Conversation
  screen, the button in the middle bar ("Español ▾") opens a chooser: installed languages, then
  *Add a language* with each pack's download size. Picking one not yet installed starts its
  download, and the setup card shows the progress. The setup card also has *Choose another
  language*. Changing language stops the conversation and clears its history.
- **Memory:** when a conversation starts, the models of languages no longer in use are freed
  first (`keepOnly`), so switching from Spanish to German does not keep both loaded.
- **Languages screen** lists what is on the phone or downloading, plus an *Add language*
  button that lists the rest with sizes.
- German and French screen texts for the other person's half. Language names come from
  Java's locale data ("Deutsch", "en alemán"), so new languages need no name table.

**Not yet:** Swedish and Turkish (no live recognizer; see `docs/models.md`). Language
detection allows Spanish near-misses (Portuguese, Galician…); German and French have no such
list yet. Measure short German sentences on the phone, and add Dutch if it is mistaken for it.

**How to test**
1. `./gradlew installDebug`, open the app. In the middle bar, tap "Español ▾".
2. Under *Add a language*, tap Deutsch. The setup card shows the download (271 MB).
3. When it is done, tap Speak and talk English, then let someone answer in German.
4. Languages screen: Deutsch is listed; *Add language* offers Français.

## After M7: Translate button (2026-12-07)

**What was done:** while someone talks, their Speak button reads *Translate* (*Traducir*).
Pressing it ends the sentence at once, without waiting for the pause. The conversation puts
an end-of-sentence marker into the mic audio (`Listener.END_OF_SENTENCE`); the listener
finishes the sentence when it reaches it, exactly as after a pause. Before any words appear,
the button does nothing (as before). The pause still works as well.

**Measured on the phone (demo):** pressed after 2.7 s of English; the translation was heard
1.23 s after the press (`reason=button`, `byButton=true` in the PIPE log).

**How to test:** tap Speak, say a sentence, then tap Translate right away instead of pausing.

## M7: Automatic language detection (done, 2026-12-07)

**Two-person test (done-when met):** Tomas ran it: "It works!" From the part of the test the
phone's log still held (1.2 s pause setting):
- 3 sentences were heard in the other language than expected and moved to the speaker's half,
  then translated the right way (the same person speaking twice in a row).
- 2 Swedish sentences (9.2 s and 3.3 s) were dropped with the note, not translated.
- One language check: median 0.21 s, at most 0.44 s.
- End of speech to translation: 1.57-1.94 s at the 1.2 s pause (about 0.7 s less at 0.5 s).

### Built (2026-12-07)

**What was done**
- **Model:** Whisper tiny is the new `lid` component of the English pack (version 4). The update
  downloads only that component (103 MB); the rest of the pack is copied. The one-button card
  now shows the real download size ("Update English (103 MB)", not the whole pack's 311 MB).
- **Listener:** each sentence starts in the expected language, so captions appear at once. Its
  audio is kept and its language checked after 1.5 s, then every 1.5 s more. If a check names the
  other language, the kept audio goes to that recognizer, which catches up (`Heard.Language`).
  At the end the whole sentence is checked once more, unless two checks in a row already agreed
  and the last one covered 3 s or more (that check would delay the translation).
- **Rules from the spike:** Portuguese, Galician, Catalan and Italian count as Spanish. Under
  1.5 s nothing is checked (expected side). A sentence in neither language of 2 s or more is
  dropped with a note: "That was not English or Español, so it was not translated."
- **Pipeline:** a sentence belongs to the side whose language was heard, so the same person
  can speak twice in a row. A tap on a side mid-conversation forces that language for its next
  sentence.
- **Settings:** *Detect language automatically*, on by default. Off brings back the old
  turn-taking and does not need the new model.
- 138 unit tests pass (fake detector and recognizers).

**Measured on the phone (demo conversation, 4 sentences, short 0.5 s pause)**
- Every sentence went to the right side. One Spanish start was named Russian at 1.5 s and put
  right by the next check.
- One check: 0.22-0.36 s. Loading the detector: 1.0 s (with the other models, before listening).
- End of speech to translation: 0.88 / 1.11 / 1.33 / 1.43 s, median about 1.2 s (target 1.5 s).
  Before skipping settled end checks it was 0.3-0.45 s more per sentence.

**How to test (done when)**
1. Settings: *Detect language automatically* on. Conversation: tap Speak.
2. Talk in any order for 20 sentences, including one person twice in a row. Each sentence of
   2 s or more should appear on its speaker's half and be spoken to the other person.
3. Say something in Swedish (2 s or more): usually a note, no translation.
4. `adb logcat -s PIPE` shows each check (`lid detected=...`) and the turn timings.

### Spike (2026-12-07)

**Setup:** a throwaway app (`spike.lid`, outside the repo) ran Whisper tiny language ID on the
Xiaomi 11T. Test speech came from LibriVox audiobooks (public domain): 3 readers each in
English, Spanish and Swedish, 10 cuts per reader for each length. Near-silent cuts were skipped.
"Right" means English or Spanish was named correctly, and Swedish was *not* taken for either.

| Speech | English | Spanish (taken for English) | Swedish let through | Time (2 threads, median) |
|---:|---:|---:|---:|---:|
| 1.0 s | 26/30 | 19/30 (5) | 12/30 | 133 ms |
| 1.5 s | 30/30 | 24/30 (3) | 10/30 | 166 ms |
| 2.0 s | 27/30 | 25/30 (2) | 4/30 | 180 ms |
| 3.0 s | 30/30 | 28/30 (0) | 4/30 | 248 ms |
| 5.0 s | 29/30 | 29/30 (0) | 2/30 | 262 ms |
| 8.0 s | 30/30 | 30/30 (0) | 1/30 | 475 ms |

- Spanish that is missed is mostly named Italian, Portuguese or Galician, not English.
- Loading the model: 0.5 s. With 1 thread a check takes 2-3x longer, so use 2.
- Whisper base: no better on this test, 2-3x slower, 57 MB more. Tiny it is.
- Not yet tested: real voices through the phone's mic in a room (the spike has a
  "Listen 2 s" button for that).

**What this means for the design**
- One check after 1.5 s is not enough on its own: 1 in 10 Spanish starts are taken for English.
- Checking again on all the speech so far, and once more when the speaker stops, is reliable
  (3 s and longer: no Spanish taken for English). The last check can run during the pause wait.
- Short replies ("Sí", "OK") are too short to judge; they should go to the side expected today.
- Swedish is mostly, not always, kept out (about 9 in 10 for whole sentences).

## After M6: pause length setting (2026-12-07)

**Why:** a 0.5 s silence ended a sentence, so people were cut off when they stopped to think.
Then the app listened for the other language, and the same person's next words came out as
ghost text. The real fix is automatic language detection, planned as M7 in PLAN.md.

**What was done**
- Settings > *Pause before translating*: 0.5 s (as before) / 0.8 s / 1.2 s. It applies from
  the next sentence. The PIPE timing log uses the chosen pause.
- Demo on the phone at 1.2 s: 1.63–1.86 s from end of speech to translation (was ~1.0 s at 0.5 s).
- Found while looking: one utterance is cut after 20 s of speech (VAD `maxSpeechDuration`), so a
  listener sees a translation now and then during long monologues.

**How to test**
Settings > Pause before translating > 1.2 s. Talk with a short pause mid-sentence: it should
wait. `adb logcat -s PIPE` shows `pause=1200ms` on each turn.

## After M6: one-button download with fallbacks (2026-12-07)

**What was done**
- **One button:** while a language is missing or outdated, the Conversation tab shows
  "Download English and Español (N MB)" (or "Update …"). One press queues every pack the
  conversation needs. The card then shows one combined progress bar, "Waiting for internet…",
  or the error with Try again, and switches to the conversation by itself when all is installed.
  The logic is `setupDownload()` in `packs/SetupDownload.kt`, unit-tested without Android.
- **Backup sources per file:** `catalog.json` files can list `mirrors`. A source that is down,
  cut off halfway (the partial file continues from the next source) or serves the wrong bytes
  moves on to the next one. None exist yet; a GitHub Releases mirror comes later.
- **Backup sources for the language list:** GitHub raw, then jsDelivr, then the saved copy,
  then a copy built into the APK (Gradle task `bundleCatalog`). The newest copy wins, judged by
  the sum of pack versions (the file's own `version` is the format and never changes).
- 109 unit tests pass.

**Tested on the phone:** Tomas deleted a pack and reinstalled it with the button: "it works".

**How to test**
1. Languages > delete Español. Go back to Conversation: "Almost ready" with a Download button.
2. Press it: progress shows; leave the app and come back; it finishes and the Speak buttons appear.
3. Turn on flight mode before pressing it: "Waiting for internet…"; turn it off and it continues.

## M6: Polish (done, 2026-12-07)

**Newcomer test (done-when met):** Tomas ran it with the app: "It works fine." One finding,
fixed below: the last conversation was still on screen when the app was opened again.

**What was done**
- **Settings:** *Speaking speed* (Slower / Normal / Faster, Piper's speed 0.8 / 1 / 1.2; the
  "Try the voice" test uses it too) and *Text size* (Normal / Large / Largest, ×1 / 1.25 / 1.5).
  Text size multiplies the phone's own font scale for the whole app, so every `sp` size grows
  and layouts measured in `dp` keep their shape.
- **History:** a History button opens the whole conversation, right way up for the phone's
  owner. Each turn shows what was said and its translation, labelled English / Español, and
  can be cleared. The two halves still show each person's own view.
- **Clear error states**
  - *No pack installed:* `findMissingPack` checks that every file a conversation needs is
    present. It only looks for files, so it is fast and works offline. Until all is ready, the
    Conversation tab shows "Almost ready" with the missing language and an Open Languages button,
    not Speak buttons that would fail. It is checked again each time the screen comes back.
  - *Out of storage:* already handled on the Languages screen since M1 ("Not enough storage. Free
    up N MB and try again."), checked before downloading.
  - *Low memory:* with every model loaded the app uses about 1 GB (`dumpsys meminfo`: 981 MB
    PSS). Before the first load, if the phone has less than 1 GB free, a dialog says so and
    offers Start anyway or Cancel. An `OutOfMemoryError` during a conversation becomes a note,
    not a crash.
  - Mic problems now add "Another app may be using it."
- **First use:** each half explains how it works in its person's language: lay the phone
  between you; tap Speak and talk; pause and the phone says it in the other language; the other
  person answers without tapping.
- **Portrait only on the Conversation tab:** the two halves face two people, which needs
  portrait. A phone lying flat also rotates at random. Other tabs still rotate.
- **Doubled translation fixed:** the Firefox en→es model turns "Thank you." (with a full stop)
  into "Gracias. Gracias." every time. "Thank you", "Thank you!" and "Thank you very much." are
  fine, so it is the model, not our code. `dropRepeatedSentences` keeps one copy when the output
  repeats a sentence back to back and the input did not. Checked on the phone: "Thank you." →
  "Gracias.".
- **A clear conversation on every visit** (Tomas, after the newcomer test): the conversation
  lives in `TranslatorApp`, which Android often keeps alive in the background, so the last one
  was still shown when the app was opened again. Leaving the app (Home, Back, another app) now
  stops and clears it, including any note. The screen turning off and rotation keep it, so a
  phone that dims mid-conversation loses nothing. Checked on the phone: kept after screen off/on,
  clear after Home and reopening.
- 84 unit tests pass (new: readiness, repeated sentences, speaking speed, reset).

**Checked on the Xiaomi 11T:** the hints in both languages, portrait switching on and off, the
History view, Largest text in the conversation, and a demo conversation (turns of 0.83–1.57 s;
the slowest was the first turn).

**Not checked on the phone:** the "Almost ready" card (it needs a pack deleted, and
re-downloading Spanish is 306 MB) and the low-memory dialog (it needs a phone short of memory).
Unit tests cover the readiness check behind the card.

**How to test (done when: someone who has never seen the app can use it without help)**
1. Hand the phone to someone new with the Conversation tab open, plus a Spanish speaker (or
   someone reading Spanish lines). Don't explain anything.
2. Watch: do they find Speak, wait for the translation, and let the other person answer
   without tapping? Do they find History?
3. Settings: try Speaking speed and Text size.

## M5: Full conversation pipeline (done, 2026-12-07)

**Two-person test (done-when met):** Tomas and a second person held a real English↔Spanish
conversation on the Xiaomi 11T: two conversations, 10 translated turns, one tap to switch
language, and the mic turning off after 10 s of silence. Everything worked as intended. End
of speech to translation heard (the `turn` log's estimate, which the demo showed is within
±0.2 s of the measured value): **0.81–1.10 s, median ≈ 1.0 s**, under the 1.5 s target.
Translation took 29–85 ms, the voice started in 168–349 ms, and finishing the text took
95–258 ms.

**What was done**
- `ConversationPipeline` runs the conversation: listen to one person, translate, speak to
  the other, then listen to the other person (PLAN.md decision 2). It talks to the three engines
  through small interfaces (`SpeechInput`, `TextTranslator`, `SpeechOutput` in `Stages.kt`), so
  its 10 unit tests use fakes. 73 unit tests pass.
  - All six models (speech recognition, translation and voice, for both languages) load before
    the mic opens. That takes about 7.7 s the first time; later turns load nothing.
  - **Half-duplex** (decision 3): one mic stream for the whole conversation. Its audio is
    dropped while a translation plays and for 300 ms after, against room echo.
  - **Tap your side** at any time: while someone is talking, it switches language and drops
    the unfinished words. While a translation plays, it stops the voice and listens to whoever
    tapped. Tapping the side that is already listening does nothing, so no words are lost.
  - **Live translated captions** (decision 4): the partial text is translated at most every
    500 ms, one at a time, and shown on the listener's half.
  - The silence timeout from Settings ends the conversation with a note. A missing pack, a
    mic problem or a crash in an engine shows a note instead of closing the app.
- Conversation screen: the top half is upside down for the person across the table (Spanish),
  the bottom half is for the phone's owner (English). Each half shows its person's own words
  small and the other person's words, translated, large, and has its own Speak button. The
  middle bar has Stop and Clear. The screen stays on during a conversation, and leaving the app
  stops the mic.
- The M3/M4 test panels moved to Settings → Test tools.
- Debug builds have a **Demo** button. It plays a scripted four-turn exchange of synthesized
  speech into the pipeline in real time, in place of the mic, so timings can be measured.

**Timing (Xiaomi 11T, demo, 8 turns, `adb logcat -s PIPE`)**

Each turn logs `turn en->es ... pause= finish= mt= ttsStart= endOfSpeechToAudio=`. The demo
also logs the moment its speech audio really ended, which checks that estimate:

| Stage | Time |
|---|---:|
| Pause until the VAD calls the sentence finished | 500 ms (setting) |
| Finishing the text (`finish`) | 59–179 ms |
| Translation | 44–153 ms |
| Synthesis until the voice is heard | 250–430 ms |
| **End of speech → translation heard, measured** | **789–1178 ms, median ≈ 1.07 s** |

That is under the 1.5 s target. "Heard" is when AudioTrack's playback reaches the first sample.
The speaker hardware adds a little after that, typically a few tens of ms.

**A measuring bug found and fixed:** the first demo showed 2.5–3.7 s, with "first audio" at
1.8–3.0 s. During that time the app was almost idle (`top -H`), and synthesis alone ran 10×
faster than real time. The timer was wrong, not the pipeline: Piper hands over a whole sentence
at once, and the timer stopped only after the blocking `AudioTrack.write` returned, when most of
the sentence had already played. The M2 numbers ("about 0.2 s") had the same flaw and only
looked right because the test text starts with the one-word sentence "Hello!". `AudioPlayer` now
reports when playback actually reaches the first sample. The voice also uses 4 threads instead of
2, since recognition and speech never run at the same time.

**Seen in the demo, not fixed here**
- The synthetic voice is sometimes misheard ("ticket" → "ticky"). Real voices will differ.
- Bergamot doubled a short sentence once ("Thank you." → "Gracias. Gracias.").
- Landscape still splits the screen top and bottom, so each half is short. Worth a look in M6.

**How to test**
1. Install English and Español in Languages, open Conversation.
2. Debug build: tap **Demo** and listen; `adb logcat -s PIPE | grep -E "turn|speech ended"`.
3. With two people: the person holding the phone taps **Speak** and talks in English, then
   waits. The phone speaks Spanish, and the mic turns to Spanish by itself. The other person
   answers in Spanish, and so on. Try tapping during playback, and staying silent until the
   timeout.
4. **Done when:** a real two-person English↔Spanish exchange works, with the median under
   1.5 s. Met; see the two-person test above.

## After M4: the mic turns itself off after silence (2026-12-07)

**What was done**
- Settings has "Turn off the microphone": 5 s, 10 s (default), 30 s, 1 min or Never. It counts
  time without speech (Silero VAD), so the mic stays on while people keep talking, and it also
  turns off if nobody says anything after it is switched on.
- `Listener.listen` takes the timeout, stops reading the mic when it runs out, finishes any
  sentence in progress, and emits `Heard.SilenceTimeout`. The log says
  `asr mic off lang=en after 10s of silence`.
- The test screen shows "Mic turned off after 10 s of silence." and while listening says the
  mic also turns off after that many seconds of silence.
- 59 unit tests pass (5 new: timeout, speech restarts the count, silence before speaking,
  Never, a sentence in progress is kept).

**Tested on the Xiaomi 11T:** the choice is saved (checked in the settings file). With 10 s,
the mic stayed on through 7 sentences of talk in the room, then turned off by itself after
10 s of quiet and showed the message.

**Text Tomas did not say:** during the M4 test, words appeared while Tomas was silent. That
text cannot be recovered: the app deliberately never logs or stores what it hears, and the
screen was cleared when the app was reinstalled. The log has very short sentences (3-25
characters) that are likely candidates. Streaming models often turn breathing or room noise
into short words.

**Fixed: only speech reaches the recognizer.** `Listener` now gives the speech model only the
audio Silero VAD marks as speech. Silence and noise between sentences are never decoded, so they
cannot become text. The VAD notices speech about 0.25 s after it starts, so the last 0.6 s of audio
is kept and fed in first; the self-test sentences still come out complete (73 and 81 characters,
exact text). With the real mic in a quiet room for 10 s, nothing appeared, the recognizer was
not run at all, and the mic turned off on time. 63 unit tests pass (4 new: noise alone, noise
between sentences, a word's soft start kept, older noise dropped).

Tomas confirmed it on the phone: no invented text during silence.

Limit: noise in the 0.6 s right before someone speaks is heard together with the first word,
and noise the VAD itself takes for speech (e.g. a cough close to the mic) can still produce a
word. If that shows up in practice, raise the VAD threshold (0.5) in `SileroPauseDetector`.

## M4: Streaming speech recognition (done, 2026-12-07)

**What was done**
- `MicRecorder` records 16 kHz mono audio in 100 ms chunks (the "voice recognition" mic source)
  and stops when the caller stops collecting.
- `SherpaAsrEngine` runs the streaming Kroko Zipformer models. `Listener` turns audio into
  `Partial` text while someone speaks and `Final` text after a pause, keeps each language's model
  loaded, and logs under `PIPE` (`asr final lang= reason=pause|stop chars= audio= decode= finish=`).
- Pause detection uses **Silero VAD** (`SileroPauseDetector`, 0.5 s of silence), not
  sherpa-onnx's built-in rules. See "Why VAD" below.
- The Conversation tab has "Try listening": Speak English / Hablar español, live text, Stop. It
  asks for the microphone permission on first use; if refused, it explains why and links to the
  app's settings. Debug builds also have "Self-test" buttons that feed a synthesized voice instead
  of the mic, so recognition can be checked without speaking.
- Pack updates now reuse unchanged components (copied from the installed pack). English v3 added
  the 644 KB VAD model, and updating to it downloaded only that file and took under 20 s
  (the v1 to v2 update had fetched all 207 MB).
- 54 unit tests pass (15 new: listener partials and finals, held-back words, streams per
  utterance, stop, missing VAD model, update reuse, resampling).

**Why VAD: what the phone showed**
- The Kroko model updates its text in steps of about 1.3 s of audio, so each word appears up to
  1.3 s after it is spoken, and the final punctuation up to 2.3 s after.
- sherpa-onnx's pause rule counts from the last word the model emitted. With a 0.6 s rule, a
  sentence ended 1.1 s after the speaker stopped in Spanish but 2.6 s in English, and a late "."
  was sometimes split off as a sentence of its own.
- Ending the stream with only 0.3 s of padding lost the last word ("airport").
- Now Silero VAD hears the pause, and the stream is given 1.5 s of silence all at once. The model
  decodes that in 58-95 ms and emits every remaining word, so nobody waits the 1.3 s.

**Tested on the Xiaomi 11T** (self-test: a synthesized sentence pair, then silence)

| | English | Spanish |
|---|---|---|
| Text | Exact, with punctuation | Exact, with accents and ¿ |
| Final text after the audio ended | 0.4 s | 0.6 s |
| Of which finishing the stream | 58-72 ms | 89-95 ms |
| Decoding 4.2 s of speech, total | 336-361 ms | 413-433 ms |
| Model load, first use | 3.1 s | 5.4 s |

- The two sentences in each test were not split apart, so a short breath between sentences does
  not end the utterance.
- Memory: about 690 MB with both speech models and one voice loaded.
- Bug found and fixed: sherpa-onnx aborts the whole app if one stream gets two sample rates. All
  audio is now 16 kHz (the self-test resamples the voice), and each utterance gets a fresh stream.

**Speaking check (Tomas, on the phone):** text appeared live in English and Spanish. The log shows
19 sentences made final by a pause (12 English, 7 Spanish), the longest 28 s of audio and
190 characters. Finishing a sentence took 78-216 ms. Tomas found the mic staying on after each
sentence surprising, so the screen now says "Mic on. A pause ends a sentence; Stop turns the mic
off." whenever it listens. Whether the mic should stay on in a real conversation is decided in M5.

**Notes for M5**
- Model load takes 3-5 s, so load both languages' speech models when a conversation opens
  (`Listener.preload`).
- Expected time from end of speech to spoken translation: about 0.5 s pause + 0.1 s finish +
  0.1 s translation + 0.2 s until the voice starts, so about 0.9 s against the 1.5 s target.

**How to test**
1. Languages: update English to version 3 if it says Update.
2. Conversation tab: press "Speak English", allow the microphone, and say a sentence or two with
   a pause between them. Words appear in italics as you talk; after a pause they become normal text.
3. Press Stop in the middle of a sentence: it is finished, not lost. Repeat with "Hablar español".
4. `adb logcat -s PIPE` shows one `asr final` line per sentence.

## M3: Translation (done, 2026-12-07)

**What was done**
- translate-kit 0.5.1 added (the prebuilt Bergamot library chosen in M0). It adds 6.8 MB of
  native code for arm64.
- `TranslationFiles.route` works out which models a direction needs. Models only go to and from
  English, so Spanish → English is one step; a later pair like French → Spanish would be two
  (fr→en, then en→es). It finds the files by name pattern (`model.*.bin`, `vocab.*.spm`,
  `lex.*.bin`) in `es/mt_to_en` and `es/mt_from_en`.
- `Translator` runs on its own thread and keeps every model it has used loaded (about 40 MB
  each), so switching direction in a conversation costs nothing. A model from an older pack
  version is closed and reloaded. Timings are logged under `PIPE`
  (`mt es->en chars= steps= load= translate=`).
- `VoiceUnavailableException` became `PackUnavailableException`, shared by speech and translation.
- The Conversation tab, still a placeholder until M5, has "Try translation": a text field and
  English → Español / Español → English buttons. It shows the result and how long it took.
- 39 unit tests pass (10 new: routes, missing or outdated packs, two-step chaining, both
  directions staying loaded, reload after a pack update, unloading).

**Tested on the Xiaomi 11T** (times from the `PIPE` log, model already loaded)

| Direction | Sentences | Fastest | Slowest | Target |
|---|---|---:|---:|---:|
| English → Spanish | 4 sentences, 25-74 chars, 9 runs | 30 ms | 98 ms | 300 ms |
| Spanish → English | 3 sentences, 18-76 chars, 9 runs | 26 ms | 121 ms | 300 ms |

- First use of each direction loads the model: 130 ms (en→es) and 248 ms (es→en). The very first
  Spanish sentence then took 295 ms, so the first translation after starting the app took about
  0.5 s in total. M5 can load both models when a conversation opens to hide this.
- Example: "Could you tell me how much this costs and whether you accept credit cards?" became
  "¿Podría decirme cuánto cuesta esto y si acepta tarjetas de crédito?".
- One mistranslation: "Quiero comprar un billete para el tren de las ocho." became "I want to buy
  a ticket for the eight-year train." (should be "eight o'clock train"). This is the model's own
  quality, not a bug in the app.
- Not tested on the phone: the "Install Español in Languages first" message (would need deleting
  the 306 MB pack). The unit tests cover it, and it uses the same code path as the voice test.

**How to test**
1. Install English and Español in Languages.
2. Conversation tab: press "English → Español", then type Spanish and press "Español → English".
3. `adb logcat -s PIPE` shows `mt loaded` once per direction, then `translate=` for each sentence.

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

*Correction (M5):* "first audio" here was also measured after a blocking write, and is only
right because each test text starts with a one-word sentence. See M5 for the real numbers.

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
