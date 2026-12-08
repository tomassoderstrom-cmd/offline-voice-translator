# M0: models, libraries and licenses

Checked 2026-12-07. Sizes and checksums come from release metadata (Hugging Face,
Mozilla Remote Settings, GitHub). The `tokens.txt` checksums were computed from downloaded
copies, and the English to Spanish translation files were downloaded and matched their checksums.

## Status

M0 is **done**. The translate-kit spike ran on a Xiaomi 11T (arm64, Android 14, 8 GB RAM)
with the English to Spanish model:

| Step | Time |
|---|---|
| Library init | 18 ms |
| Model load | 151 ms |
| One sentence, median of 15 runs (5 sentences x 3) | 57 ms |
| One sentence, slowest (first run of a long sentence) | 119 ms |

Target in PLAN.md M3 is under 300 ms. Example output: "Where is the nearest train station?"
became "¿Dónde está la estación de tren más cercana?". Spanish to English was not run; it uses
the same kind of model and size.

## Decisions (approved by Tomas, 2026-12-07)

| # | Decision | Why |
|---|---|---|
| 1 | Bergamot: use the prebuilt `com.duckduckgo.translatekit:translate-kit-android:0.5.1` | No NDK, CMake or Rust setup. |
| 2 | Pin sherpa-onnx **1.13.8**, not the newer 2.x | 2.x removed espeak-ng, which Spanish Piper speech needs (see below). |
| 3 | License the app **GPL-3.0** | sherpa-onnx 1.13.8 builds in espeak-ng, which is GPL-3.0. |
| 4 | Catalog: each component is a **list of files** (changes the format in PLAN.md) | Every file then has its own checksum and no `.tar.bz2` library is needed. |

## Bergamot on Android

| Option | Effort | Notes |
|---|---|---|
| (a) Build bergamot-translator with the NDK and write JNI | High | This PC has no NDK or CMake installed. |
| (b) Rust bindings (davidv's `translator-rs`, MIT) | High | This PC has no Rust either. The app `offline-translator` itself is GPL-3.0. |
| (c) **Prebuilt AAR: [duckduckgo/translate-kit](https://github.com/duckduckgo/translate-kit)** | Low | Apache-2.0, on Maven Central, 6.7 MB, arm64-v8a and x86_64, minSdk 28. |

(c) was not one of the options in PLAN.md. Its risk is age: the repository dates from
June 2026 and is still at 0.x. If it fails the spike, fall back to (b).
It expects uncompressed model files, and its calls block, so they must run off the main thread.

## Speech output: the sherpa-onnx 2.x problem

sherpa-onnx 2.0.0 [removed espeak-ng and piper-phonemize](https://github.com/k2-fsa/sherpa-onnx/pull/4055),
the parts that turn written text into sounds for Piper voices. In 2.x the app must either supply
those sounds itself (using a GPL library) or provide a pronunciation dictionary. A dictionary is
published for US English but **not for Spanish**. 1.13.8 is the last release before the change.
The cost of pinning it is that later fixes in 2.x are not available.

## Files

### Speech recognition (streaming Zipformer, Kroko)

English:

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `encoder.onnx` | 70,092,599 | `d4881c57449d581e0770fd53fa66c2fdc6cd167d92ece7c715e603defc96d9d4` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06/resolve/572aaf4e2e0c603c3fc2a574d096e755a178faa1/encoder.onnx) |
| `decoder.onnx` | 617,488 | `455ba38466fce8d5a57e7db68a323b684079ca4d9e1dd93a740d9b2429aae3b1` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06/resolve/572aaf4e2e0c603c3fc2a574d096e755a178faa1/decoder.onnx) |
| `joiner.onnx` | 336,817 | `d406f616736350e2a7df3e39398b78eb2fc1a2ca6973a19d3853fa3227e25b52` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06/resolve/572aaf4e2e0c603c3fc2a574d096e755a178faa1/joiner.onnx) |
| `tokens.txt` | 6,310 | `396dbeb5f4858875690716084f54e90d339679d0ba3e6b5b584f3d7589254d2d` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06/resolve/572aaf4e2e0c603c3fc2a574d096e755a178faa1/tokens.txt) |

Spanish:

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `encoder.onnx` | 154,878,102 | `2d9f5ef87d1a5257f8a6687e21501c56f3aa2fcbfcfab9364dcc4ce4e06ae81b` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06/resolve/20cf7a4921613397841d31168796cade5b866585/encoder.onnx) |
| `decoder.onnx` | 617,488 | `d4ce176b94b25f7acc88717bc3f704fcf5d6e131aaac2e0cabab3885541181ee` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06/resolve/20cf7a4921613397841d31168796cade5b866585/decoder.onnx) |
| `joiner.onnx` | 336,817 | `dae35df88d676e320fcdb99217328e66dcf722bf11b0f2459e14ddb5b982ded5` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06/resolve/20cf7a4921613397841d31168796cade5b866585/joiner.onnx) |
| `tokens.txt` | 6,385 | `1be5e0a58e05d06d327df4c6b7b5e4f8aba01da6981eb016fcaceafc6a56680f` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-es-kroko-2025-08-06/resolve/20cf7a4921613397841d31168796cade5b866585/tokens.txt) |

### Translation (Mozilla, base-memory models)

Spanish to English (`mt_to_en`, version 2.0):

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `lex.50.50.esen.s2t.bin` | 4,636,248 | `e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa` | [link](https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/a55a9cf2-8a8c-4942-a528-91e93d081746.bin) |
| `model.esen.intgemm.alphas.bin` | 31,561,787 | `4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033` | [link](https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/d7256ea9-7731-4f15-866c-62998eef93b9.bin) |
| `vocab.esen.spm` | 816,054 | `5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad` | [link](https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/8695cc3d-7897-4c29-808b-bc983a93d1cd.spm) |

English to Spanish (`mt_from_en`, version 2.1):

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `lex.50.50.enes.s2t.bin` | 4,198,436 | `7d51237c0a07027dcd61643cfbbb0f8c48597d19907ef53d2cae9d6bec2cf25c` | [link](https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/1834a61e-0331-4c4a-bbc0-dda02afa8188.bin) |
| `model.enes.intgemm.alphas.bin` | 31,561,787 | `3b1c399511c01c84c36fae5c0524df44096288efdc8236e182b5c97d7ad2244c` | [link](https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/a4ba0e94-16de-4058-9a44-5bbbbb3c8640.bin) |
| `vocab.enes.spm` | 816,054 | `5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad` | [link](https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models/170634fd-511a-4a28-b723-0a1025c67feb.spm) |

The vocabulary file is identical in both directions.

### Voices (Piper, packaged for sherpa-onnx)

Each pack has a female and a male voice; Settings has one Female / Male switch for all languages
(decided 2026-12-07). The catalog's `voices` list links each gender to a file and speaker number.

English female, `en_US-ljspeech-medium`:

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `en_US-ljspeech-medium.onnx` | 63,531,507 | `8ceba58a4b540d4e7e7e24ad079cf0d92762a4fd334e059f12940787c6c37b3d` | [link](https://huggingface.co/csukuangfj/vits-piper-en_US-ljspeech-medium/resolve/34f390d13b9edbaa30c339127de0f9c4c5948c90/en_US-ljspeech-medium.onnx) |
| `tokens.txt` | 940 | `ef3a7e4a8d1af0c9d4dc45aaae1a6242ebe24a7ed6f3d025a49eb29682784c6d` | [link](https://huggingface.co/csukuangfj/vits-piper-en_US-ljspeech-medium/resolve/34f390d13b9edbaa30c339127de0f9c4c5948c90/tokens.txt) |

English male, `en_US-norman-medium`:

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `en_US-norman-medium.onnx` | 63,531,507 | `fa06b6b8b280e176b17f8424e05ca12d0223eeac9a31c87230937fe7120fbe2a` | [link](https://huggingface.co/csukuangfj/vits-piper-en_US-norman-medium/resolve/96632d35050997005e69857cbdf5352ed329bb45/en_US-norman-medium.onnx) |
| `tokens.txt` | 940 | `ef3a7e4a8d1af0c9d4dc45aaae1a6242ebe24a7ed6f3d025a49eb29682784c6d` | [link](https://huggingface.co/csukuangfj/vits-piper-en_US-norman-medium/resolve/96632d35050997005e69857cbdf5352ed329bb45/tokens.txt) |

Spanish female and male, `es_ES-sharvard-medium`. One model with two speakers: male is 0, female is 1.

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `es_ES-sharvard-medium.onnx` | 76,733,743 | `f26006cd03e2d558966fa3c49cfa9361dfa22d72197d74b6b50437cb02b8faaf` | [link](https://huggingface.co/csukuangfj/vits-piper-es_ES-sharvard-medium/resolve/2306b73bae558eddfdaee0a7ef3048a966a291d4/es_ES-sharvard-medium.onnx) |
| `tokens.txt` | 921 | `87c8ef66eae5473ed0cc0366b3964c736ca6c5f676c979522ea31234e47430b9` | [link](https://huggingface.co/csukuangfj/vits-piper-es_ES-sharvard-medium/resolve/2306b73bae558eddfdaee0a7ef3048a966a291d4/tokens.txt) |

Shared by all voices, unzips with Android's built-in zip support:

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `espeak-ng-data.zip` | 9,037,020 | `bc4525eafe31b4e3f5e43aea495f3169e97dd2544f1bbfe95514ce8a61baee39` | [link](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/espeak-ng-data.zip) |

### Pause detection (Silero VAD, added in M4)

Decides when a speaker has stopped talking. In the English pack (`vad` component, English
version 3), shared by every language. Why it is needed: see M4 in `docs/progress.md`.

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `silero_vad.onnx` | 643,854 | `9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6` | [link](https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx) |

### Language identification (Whisper tiny, M7)

Tells which language is being spoken, so the right recognizer hears it. Planned for the
English pack (`lid` component). Run through sherpa-onnx's `SpokenLanguageIdentification`
(already in 1.13.8). It needs only the encoder and decoder, not the tokens file. Spike results:
M7 in `docs/progress.md`.

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `tiny-encoder.int8.onnx` | 12,937,772 | `d24fb083ae3b1041fc24e97971d60e280c9342201fbb67b0ab428a8b4a51a434` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/65176e2deb88badc814a94058666cadccc29b61c/tiny-encoder.int8.onnx) |
| `tiny-decoder.int8.onnx` | 89,855,401 | `d2fece8dd42771f1df975c6c0445770d0c292bf7547c2cae04a6c0cc57540925` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/65176e2deb88badc814a94058666cadccc29b61c/tiny-decoder.int8.onnx) |

Whisper base (159,792,560 bytes int8) was tried too: no more accurate here and 2-3x slower.

### Library

The sherpa-onnx AAR is not on Maven Central, so it goes in the project as a downloaded file:

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `sherpa-onnx-1.13.8.aar` | 50,129,134 | `633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96` | [link](https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar) |

## Download size per language

| Pack | Contents | MB |
|---|---|---:|
| English | recognition + 2 voices | 198 |
| Spanish | recognition + 2 translation models + 1 two-speaker voice | 306 |
| Shared (in the English pack) | espeak-ng data, Silero VAD | 9.7 |
| German (M8) | recognition + 2 translation models + 2 voices | 271 |
| French (M8) | recognition + 2 translation models + 1 two-speaker voice | 222 |
| Swedish (M8, v1) | per-sentence recognition (Parakeet, 670 MB) + 2 translation models + 2 voices | 842 |
| Shared Parakeet model (2026-12-08) | recognition for every Parakeet language, downloaded once | 671 |
| Swedish (v2) and 15 other Parakeet languages | 2 translation models + 1 or 2 voices, plus Parakeet once | 106-200 |
| 8 typed languages | 2 translation models + 1 or 2 voices | 106-226 |

The English pack is 311 MB since M7 added language identification (103 MB).

### German and French (M8, 2026-12-07)

Built by `tools/make_catalog.py`, which also records every file's URL, size and sha256 in
`catalog.json` (the tables above are not repeated for them).
- Recognition: Kroko streaming Zipformer, `csukuangfj/sherpa-onnx-streaming-zipformer-{de,fr}-kroko-2025-08-06`.
- Translation: Mozilla de→en 2.0, en→de 2.1, fr→en 2.0, en→fr 2.0.
- Voices: `de_DE-kerstin-low` (female), `de_DE-thorsten-medium` (male), and
  `fr_FR-upmc-medium` (one file: Jessica is speaker 0, Pierre speaker 1).

### Swedish (M8, 2026-12-08)

No streaming recognizer exists for Swedish, so its pack has `"recognizer": "per_sentence"` and
uses Parakeet, which runs once after each pause (spike and checksums below).
- Recognition: `csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8` (the files in the next
  section).
- Translation: Mozilla sv→en 1.0 and en→sv 1.0. These are Mozilla's smaller kind (17 MB, not
  32 MB) and load in translate-kit like the others.
- Voices: `sv_SE-lisa-medium` (female) and `sv_SE-nst-medium` (male). Neither model card says
  which gender it is, so the pitch was measured on a synthesized sentence: lisa about 190 Hz,
  nst about 77 Hz.

### More languages (2026-12-08)

All built by `tools/make_catalog.py` (every file's URL, size and sha256 is in `catalog.json`).
Translation is Mozilla's newest released version in each direction.
- **Shared Parakeet model** (`"shared"` list, id `parakeet-v3`): the same four files Swedish v1
  carried in its own pack. Swedish v2 lists it in `"needs"` and has no recognizer of its own. A
  phone with Swedish v1 copies the model from the old Swedish folder instead of downloading it
  again (the files' checksums match).
- **Spoken, heard by Parakeet:** cs da el fi hu it lt lv nl pl pt ro sk sl uk.
- **Typed (`"recognizer": "none"`):** ar ca fa hi id is tr vi. Translation and voice only.
- **Left out:** Serbian (Piper's only "sr" voice speaks Sorbian), Bulgarian and Estonian (no
  Piper voice), and languages with no Mozilla model.

Voices, with gender. Piper's model cards rarely state the gender, so each voice said a sentence
in its language and its median pitch was measured (`tools/pitch_all.py` in the scratch notes;
male below about 145 Hz, female above about 170 Hz). Voices between those keep the gender of the
speaker's name and are marked *check by ear*.

| Lang | Female | Male |
|---|---|---|
| cs | (none) | `cs_CZ-jirka-medium` (158 Hz, *check by ear*) |
| da | (none) | `da_DK-talesyntese-medium` (114 Hz) |
| el | `el_GR-rapunzelina-low` (198 Hz) | (none) |
| fi | (none) | `fi_FI-harri-medium` (103 Hz) |
| hu | `hu_HU-anna-medium` (181 Hz) | `hu_HU-imre-medium` (114 Hz) |
| it | `it_IT-paola-medium` (208 Hz) | `it_IT-riccardo-x_low` (155 Hz, *check by ear*) |
| lt | `lt_LT-reginute1-medium` (168 Hz) | (none) |
| lv | (none) | `lv_LV-aivars-medium` (117 Hz) |
| nl | `nl_BE-nathalie-medium` (153 Hz, *check by ear*) | `nl_BE-rdh-medium` (112 Hz) |
| pl | `pl_PL-gosia-medium` (200 Hz) | `pl_PL-darkman-medium` (127 Hz) |
| pt | (none) | `pt_BR-faber-medium` (168 Hz, *check by ear*) |
| ro | (none) | `ro_RO-mihai-medium` (128 Hz) |
| sk | `sk_SK-lili-medium` (195 Hz) | (none) |
| sl | (none) | `sl_SI-artur-medium` (93 Hz) |
| uk | `uk_UA-ukrainian_tts-medium` speaker 0, lada (277 Hz) | same file, speaker 1, mykyta (108 Hz) |
| ar | (none) | `ar_JO-kareem-medium` (110 Hz) |
| ca | `ca_ES-upc_ona-medium` (175 Hz) | `ca_ES-upc_pau-x_low` (90 Hz) |
| fa | (none) | `fa_IR-amir-medium` (134 Hz) |
| hi | `hi_IN-priyamvada-medium` (216 Hz) | `hi_IN-pratham-medium` (101 Hz) |
| id | `id_ID-news_tts-medium` (256 Hz) | (none) |
| is | `is_IS-salka-medium` (248 Hz) | `is_IS-bui-medium` (158 Hz, *check by ear*) |
| tr | (none) | `tr_TR-dfki-medium` (112 Hz) |
| vi | `vi_VN-vais1000-medium` (232 Hz) | (none) |

A language with one voice uses it for both settings (the Settings screen says so).

Why no Turkish: Mozilla has translation models and Piper has voices, but no recognizer is both
fast and accurate enough (spike below).

Spanish is above the 150-250 MB estimate in PLAN.md. Smaller int8 voices (about 21 MB instead
of 63-77 MB) exist only as `.tar.bz2` archives. Using them needs an unpacking library or
re-hosting the files ourselves.

## Swedish and Turkish: recognition after each sentence (spike, 2026-12-07)

No streaming (live) recognizer exists for Swedish or Turkish in sherpa-onnx, so these
languages would use one that runs once per sentence, after the Silero VAD has decided the
sentence is over. Captions then appear per sentence, not word by word. The extra delay compared
with a streaming language is the time the recognizer needs for the whole sentence; the target
was at most about 1.5 s.

**Recommendation** (Swedish was added on 2026-12-08, see "Swedish" above)
- **Swedish: go, with NVIDIA Parakeet TDT 0.6B v3 (int8).** 20 % word errors, the best of
  all candidates, and 0.4-0.7 s for sentences of 2-5 s (1.1 s median for 7.6 s sentences).
  It writes capitals and punctuation, which helps the translation. Costs: 670 MB download, about
  1 GB of memory while loaded and 4 s to load. Runs with the sherpa-onnx 1.13.8 we already pin,
  so no new library. CC BY 4.0, so the app must credit NVIDIA.
- **Turkish: no-go for now.** No candidate is both fast and accurate enough. Whisper small is
  accurate (25 % word errors) but takes 5.6 s per sentence. Meta's Omnilingual ASR 300M is the
  best fast one, but still gets a third of the words wrong (33 %), writes no capitals or
  punctuation, and needs about 0.3 s per second of speech (2.9 s for an 8 s sentence). Revisit
  if a better Turkish model appears in sherpa-onnx, or try Omnilingual with the sentence decoded
  in pieces while the person is still speaking (split at short pauses), so only the last piece
  is left at the end. That idea is untested.

### Candidates

All run through sherpa-onnx's `OfflineRecognizer`, which is in our AAR 1.13.8.

| Model | Languages | Size (int8) | License | Tested |
|---|---|---:|---|---|
| Whisper tiny | 99, incl. sv and tr | 103 MB (already in the English pack for M7) | MIT | yes |
| Whisper base | same | 160 MB | MIT | yes |
| Whisper small | same | 375 MB | MIT | yes |
| Whisper turbo | same | 1,036 MB | MIT | no: larger and slower than small |
| Omnilingual ASR 300M CTC (Meta) | 1,600, incl. sv and tr | 365 MB | Apache-2.0 | yes |
| Omnilingual ASR 300M CTC v2 (2026-02-05) | same | 366 MB | Apache-2.0 | yes: no better than v1, and only as a `.tar.bz2` |
| Omnilingual ASR 1B CTC | same | about 1 GB | Apache-2.0 | no: too large |
| Parakeet TDT 0.6B v3 (NVIDIA) | 25 European, incl. sv, **not tr** | 670 MB | CC BY 4.0 | yes (Swedish) |
| Parakeet TDT 0.6B redux | same as v3 | 670 MB unpacked (only the `.tar.bz2` is smaller) | CC BY 4.0 | no: same size as v3 for us |
| Qwen3-ASR 0.6B | 30, incl. sv and tr | 878 MB packed | Apache-2.0 | no: too large, and its decoder is a small language model |

Not usable: Canary 180M (en, es, de, fr only), Cohere Transcribe (14 languages, no sv or tr),
Moonshine, Dolphin, SenseVoice and FireRed (other languages). No Swedish or Turkish Zipformer
or Kroko model exists in the sherpa-onnx releases (list checked 2026-12-07).

### Measured on the Xiaomi 11T

**Setup:** a throwaway app (`spike.asr`, outside the repo) on the Xiaomi 11T, 4 threads.
Test speech: 25 Swedish and 25 Turkish sentences from the FLEURS dev set (Google, CC BY 4.0,
read news-style sentences with many names, so harder than everyday talk), 4.4-9.8 s long
(median 7.6 s Swedish, 8.1 s Turkish). Error rates are against FLEURS's own transcripts, with
case and punctuation ignored. Each set ran twice and the second pass counts, because the app
keeps its model loaded between sentences. The phone was short of free memory (4.8 GB in swap
from other apps), so times varied about 20 % between runs.

| Model | Swedish word / letter errors | Turkish word / letter errors | Time per sentence, Swedish (median, max) | Turkish | Memory | Load |
|---|---:|---:|---:|---:|---:|---:|
| Whisper tiny | 89 % / 42 % | 67 % / 31 % | 0.97 s, 1.9 s | 1.10 s, 2.0 s | 0.4 GB | 0.8 s |
| Whisper base | 63 % / 24 % | 49 % / 22 % | 1.88 s, 4.2 s | 1.86 s, 3.5 s | 0.6 GB | 1.0-1.5 s |
| Whisper small | 29 % / 10 % | 25 % / 6 % | 5.6 s, 11.1 s | 5.6 s, 10.8 s | 0.9 GB | 3.0-3.4 s |
| Omnilingual 300M | 45 % / 11 % | 33 % / 7 % | 2.66 s, 4.4 s | 2.89 s, 4.0 s | 0.8 GB | 1.2-2.0 s |
| Omnilingual 300M v2 | 43 % / 10 % | 33 % / 7 % | 2.66 s, 4.9 s | 2.91 s, 5.0 s | 0.8 GB | 1.2 s |
| **Parakeet TDT 0.6B v3** | **20 % / 6 %** | (no Turkish) | **1.12 s, 2.7 s** | | 1.0 GB | 4.2 s |

Memory is the app's peak resident size minus what it used before loading the model.

**Shorter sentences** (the first 2, 3 and 4 s of the same clips, time only, median):

| Model | 2 s | 3 s | 4 s |
|---|---:|---:|---:|
| Parakeet v3 (Swedish) | 0.38 s | 0.51 s | 0.64 s |
| Omnilingual 300M (Swedish and Turkish alike) | 0.59 s | 0.89 s | 1.19 s |
| Whisper base (Swedish) | 0.71 s | 0.91 s | 1.27 s |

Parakeet needs about 0.15 s per second of speech, Omnilingual about 0.3 s. Whisper small
needs 2 s even for a warm-up on 2 s of silence, so it can never meet the target on this phone.

Examples (FLEURS text first):
- Swedish, Parakeet: "Du kan se pyramiderna i mörkret och du kan se dem i tystnad innan
  föreställningen börjar." → "Du kan se pramiden i mörket, och du kan se den i tystnaden innan
  föreställningen börjar."
- Turkish, Omnilingual: "WiFi ile çalışan bir kapı zili yaptığını söyledi." → "bayfa iley
  çalışan bir kapız ili yaptığını söyledi"; Whisper small got it right but took 3.7 s for 4.4 s of speech.

### What Swedish with Parakeet means for the app

- **Fits the design without changes.** `AsrStream` already has `accept`, `decode` and `finish`.
  A per-sentence engine only collects audio in `accept`, returns no text in `decode`, and runs
  the model in `finish`, which the listener calls after the pause. No change to PLAN.md's
  architecture; the per-sentence fallback is already listed under Risks.
- **Captions:** the Swedish speaker's words, and the live translated captions on the English
  side (PLAN decision 4), appear only when the sentence ends. A "listening…" mark should show
  that speech was heard. English captions stay live.
- **Delay:** for sentences of 2-5 s, 0.4-0.7 s more than a streaming language; for the long
  test sentences 1.1 s median. Only sentences of about 9 s or more go past the 1.5 s target
  (worst seen: 2.7 s for 9.8 s).
- **Size and memory:** a Swedish pack would be about 0.8 GB (Parakeet 670 MB plus translation
  and voices), against 0.2-0.3 GB for the other languages. Memory with English and Swedish
  loaded would be about 2 GB instead of 1.1 GB; measure that on the phone. Load it when the
  conversation starts (4 s), as now.
- **Bonus:** the same Parakeet model also covers Danish, Finnish, Dutch, Polish and 18 more
  European languages, so one download could serve several packs.
- **Language detection (M7):** Whisper tiny would need Swedish as a conversation language, and
  Norwegian and Danish probably counted as Swedish (as Portuguese counts as Spanish). Check this.

### Files (Parakeet v3, recommended for Swedish)

From [csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8),
revision `ed5d745623472f97cfc2e6c2916ee248798fc5a8`. Model type `nemo_transducer`. Checksums
were computed from downloaded copies.

| File | Bytes | sha256 | URL |
|---|---:|---|---|
| `encoder.int8.onnx` | 652,282,294 | `1afbe69c1ffdabee94755f42e4daf1d93549131a3da11356bda84fcef0f2c479` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8/encoder.int8.onnx) |
| `decoder.int8.onnx` | 11,845,274 | `0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8/decoder.int8.onnx) |
| `joiner.int8.onnx` | 6,355,277 | `cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8/joiner.int8.onnx) |
| `tokens.txt` | 93,939 | `d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/ed5d745623472f97cfc2e6c2916ee248798fc5a8/tokens.txt) |

### Files (other candidates tested)

| Model | File | Bytes | sha256 | URL |
|---|---|---:|---|---|
| Omnilingual 300M | `model.int8.onnx` | 365,352,120 | `e7c4e54ee4c4c47829cc6667d5d00ed8ea7bef1dcfeef0fce766f77752a2726c` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-int8-2025-11-12/resolve/6abf1ece20cd2308bdb7d13cd78ec1c44fa4c094/model.int8.onnx) |
| Omnilingual 300M | `tokens.txt` | 86,423 | `a7a044c52cb29cbe8b0dc1953e92cefd4ca16b0ed968177b6beab21f9a7d0b31` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-int8-2025-11-12/resolve/6abf1ece20cd2308bdb7d13cd78ec1c44fa4c094/tokens.txt) |
| Omnilingual 300M v2 | archive `.tar.bz2` | 292 MB | `951b32409aade32bd525310bb39e9666773ba3fc611a39e817f620936d76c631` | [link](https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-v2-int8-2026-02-05.tar.bz2) |
| Whisper small | `small-encoder.int8.onnx` | 112,442,483 | `4cbe7b22fa9026b843b60a68640c747de05bafb1a11b57edc0e66c232d9f33a9` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/8f3c18b358db4d1f2fc1eae49d75cd20989e4309/small-encoder.int8.onnx) |
| Whisper small | `small-decoder.int8.onnx` | 262,226,114 | `acad50b5c782696e91b55914cc5ab4f756f1532f76e22aa6fc615f39fb69a8ee` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/8f3c18b358db4d1f2fc1eae49d75cd20989e4309/small-decoder.int8.onnx) |
| Whisper base | `base-encoder.int8.onnx` | 29,120,534 | `0b8fb1304b6109976038efff5ace81720e00386f3ff6b54ee8c75291ca0a1e11` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/bb53ee204431c90d314c1cc08d28d23e5b7927cc/base-encoder.int8.onnx) |
| Whisper base | `base-decoder.int8.onnx` | 130,672,026 | `9759d217388a01b3a4c7c15533201067b48ae819c4daafc8624e64b9409dc02d` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/bb53ee204431c90d314c1cc08d28d23e5b7927cc/base-decoder.int8.onnx) |
| Whisper (all sizes) | `tiny-tokens.txt` | 816,730 | `b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126` | [link](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/65176e2deb88badc814a94058666cadccc29b61c/tiny-tokens.txt) |

Whisper tiny's encoder and decoder are listed above under Language identification.

## Licenses

| Item | License | Caveat |
|---|---|---|
| sherpa-onnx | Apache-2.0 | |
| espeak-ng (inside sherpa-onnx 1.13.8) | GPL-3.0 | Decides the app license. |
| translate-kit | Apache-2.0 | Bundles Bergamot (MPL-2.0) and other [listed components](https://github.com/duckduckgo/translate-kit/blob/main/THIRD_PARTY_LICENSES.md). |
| Mozilla translation models | MPL-2.0 | As listed in translate-kit's license file. |
| Whisper tiny (language identification) | MIT | [openai/whisper](https://github.com/openai/whisper); ONNX export by sherpa-onnx. |
| Silero VAD | MIT | [snakers4/silero-vad](https://github.com/snakers4/silero-vad). |
| Kroko recognition models | CC-BY-SA (community models) | From the [Kroko model card](https://huggingface.co/Banafo/Kroko-ASR). No version number given, and the card's license field reads "other / test". |
| Voice `en_US-ljspeech-medium` | Public domain dataset, trained from scratch | |
| Voice `en_US-norman-medium` | Public domain dataset (LibriVox), trained from scratch | |
| Voice `de_DE-thorsten-medium` | CC0 dataset | Fine-tuned from the Flemish `rdh` voice (CC0). |
| Voice `de_DE-kerstin-low` | CC0 dataset | Low quality (16 kHz); the only clean-licensed German female voice. Fine-tuned from `ryan` (low). |
| Voice `fr_FR-upmc-medium` | CC BY-SA 4.0 dataset (attribution required) | Fine-tuned from `hifi_tts_92`. |
| Parakeet TDT 0.6B v3 (Swedish recognition) | CC BY 4.0 (attribution required) | [nvidia/parakeet-tdt-0.6b-v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3); ONNX export by sherpa-onnx. |
| Voice `sv_SE-nst-medium` | CC0 dataset (NST, Språkbanken), trained from scratch by KBLab | |
| Voice `sv_SE-lisa-medium` | Not stated | The model card only says it was fine-tuned from a Norwegian `talesyntese` voice; no dataset or license for Lisa's own recordings. The only other packaged Swedish voice (`nst`) is male. Accepted for now, like `sharvard`. |
| Voice `es_ES-sharvard-medium` | CC BY 3.0 dataset (attribution required) | This package was fine-tuned from the English `lessac` voice, whose [dataset license](https://www.cstr.ed.ac.uk/projects/blizzard/2013/lessac_blizzard2013/license.html) is research-only. Accepted for now (2026-12-07): every ready-made Spanish voice has this lineage. |
| Parakeet as a shared model (2026-12-08) | CC BY 4.0 | Same files as Swedish v1, now used by 16 languages. |
| Voices `cs jirka`, `da talesyntese`, `el rapunzelina`, `fi harri`, `hu anna`, `hu imre`, `it paola`, `lv aivars`, `nl nathalie`, `nl rdh`, `pl gosia`, `pl darkman`, `pt_BR faber`, `ro mihai`, `sk lili`, `uk ukrainian_tts`, `fa amir` | CC0 (dataset or model card) | From the rhasspy/piper-voices model cards. |
| Voices `lt reginute1`, `sl artur`, `vi vais1000` | CC BY 4.0 (attribution required) | |
| Voices `ca upc_ona`, `ca upc_pau` | CC BY-SA 3.0 ES (attribution required) | |
| Voices `hi priyamvada`, `hi pratham`, `tr dfki` | CC BY-NC-SA (non-commercial) | Fine for this free app; would block a paid one. |
| Voices `it riccardo` (M-AILABS), `ar kareem`, `is salka`, `is bui` (Talrómur), `id news_tts` | "See URL" on the model card | Datasets published for open use, but the card gives no license name; `id news_tts` links to an unrelated page. Accepted for now, like `sharvard`. |
### Voices not chosen

- `de_DE-ramona`, `de_DE-eva_k`: M-AILABS dataset, whose license is only "see URL".
- `fr_FR-tom-medium`: AGPL-3.0.
- `fr_FR-siwis-medium` (CC BY 4.0, female) and `fr_FR-gilles-low` (CC0, male) would also do;
  `upmc` was chosen because one file gives both voices.

- `en_US-lessac`: restrictive dataset license (above).
- `en_US-ryan`, `en_US-hfc_*`: CC BY-NC-SA 4.0 (non-commercial).
- `es_ES-davefx` (used before 2026-12-07): CC0 dataset, `lessac` lineage, male only.
- `es_MX-ald`: Unlicense dataset, but fine-tuned from `davefx`, so same lineage.
- `es_AR-daniela`: CC BY-SA 4.0 dataset, `lessac` lineage.
- `es_MX-claude`: card says Apache-2.0, but the data's origin is unclear.
- `es_ES-carlfm`: public domain and trained from scratch, but lowest quality (x_low). Use it if lineage must be clean.

Piper's own repository retrained `davefx`, `ald` and `sharvard` from clean bases (CC0 and
CC BY 4.0) in November 2026. Those versions are not packaged for sherpa-onnx and use a newer
Piper feature (`vowel_clusters`) that sherpa-onnx 1.13.8 may not support. Repackaging them is
a possible later fix for the `lessac` caveat.

## Not needed yet

silero-vad: PLAN.md adds it only if the built-in endpoint rules are not enough.
