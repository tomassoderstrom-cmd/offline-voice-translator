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

The English pack is 311 MB since M7 added language identification (103 MB).

### German and French (M8, 2026-12-07)

Built by `tools/make_catalog.py`, which also records every file's URL, size and sha256 in
`catalog.json` (the tables above are not repeated for them).
- Recognition: Kroko streaming Zipformer, `csukuangfj/sherpa-onnx-streaming-zipformer-{de,fr}-kroko-2025-08-06`.
- Translation: Mozilla de→en 2.0, en→de 2.1, fr→en 2.0, en→fr 2.0.
- Voices: `de_DE-kerstin-low` (female), `de_DE-thorsten-medium` (male), and
  `fr_FR-upmc-medium` (one file: Jessica is speaker 0, Pierre speaker 1).

Why no Swedish or Turkish: Mozilla has translation models and Piper has voices for both, but
there is no streaming (live) recognition model for them in sherpa-onnx. They need a
recognizer that works after each sentence (VAD plus Whisper or similar), which is a later spike.

Spanish is above the 150-250 MB estimate in PLAN.md. Smaller int8 voices (about 21 MB instead
of 63-77 MB) exist only as `.tar.bz2` archives. Using them needs an unpacking library or
re-hosting the files ourselves.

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
| Voice `es_ES-sharvard-medium` | CC BY 3.0 dataset (attribution required) | This package was fine-tuned from the English `lessac` voice, whose [dataset license](https://www.cstr.ed.ac.uk/projects/blizzard/2013/lessac_blizzard2013/license.html) is research-only. Accepted for now (2026-12-07): every ready-made Spanish voice has this lineage. |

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
