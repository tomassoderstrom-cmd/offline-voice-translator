"""Builds catalog.json from the model sources listed in docs/models.md.

Sizes and sha256 come from the publishers' metadata. Files that publish no sha256
(small tokens.txt files) are downloaded and hashed. Run: python tools/make_catalog.py
"""
import hashlib
import json
import pathlib
import urllib.request

UA = {"User-Agent": "catalog-builder"}
MOZ = "https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records"
MOZ_FILES = "https://firefox-settings-attachments.cdn.mozilla.net/"


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA)) as r:
        return r.read()


def hf(repo, names):
    """Files from a Hugging Face repo, pinned to its current commit."""
    rev = json.loads(get(f"https://huggingface.co/api/models/{repo}"))["sha"]
    tree = {e["path"]: e for e in json.loads(get(f"https://huggingface.co/api/models/{repo}/tree/{rev}"))}
    out = []
    for name in names:
        e = tree[name]
        url = f"https://huggingface.co/{repo}/resolve/{rev}/{name}"
        sha = (e.get("lfs") or {}).get("oid") or hashlib.sha256(get(url)).hexdigest()
        out.append({"name": name, "url": url, "sha256": sha, "bytes": e["size"]})
    return out


def mozilla(records, src, dst, version=None):
    """Mozilla's Bergamot model for src -> dst; by default the newest released version (no "a")."""
    if version is None:
        released = {r["version"] for r in records
                    if r.get("fromLang") == src and r.get("toLang") == dst and "a" not in r["version"]}
        version = max(released, key=lambda v: tuple(int(x) for x in v.split(".")))
    out = []
    for r in records:
        if r.get("fromLang") == src and r.get("toLang") == dst and r.get("version") == version:
            a = r["attachment"]
            out.append({"name": a["filename"], "url": MOZ_FILES + a["location"], "sha256": a["hash"], "bytes": a["size"]})
    assert len(out) == 3, (src, dst, version)
    return sorted(out, key=lambda f: f["name"])


def asr(lang):
    return hf(f"csukuangfj/sherpa-onnx-streaming-zipformer-{lang}-kroko-2025-08-06",
              ["encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt"])


def parakeet():
    """NVIDIA Parakeet TDT 0.6B v3 (CC BY 4.0), run once per sentence. For languages with no
    streaming model (Swedish); one model covers 25 European languages. Spike: docs/models.md."""
    return hf("csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8",
              ["encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"])


def tts(voice):
    return hf(f"csukuangfj/vits-piper-{voice}", [f"{voice}.onnx", "tokens.txt"])


def espeak_data():
    """Pronunciation data that Piper voices need in sherpa-onnx 1.13.8. One zip, unpacked on install."""
    rel = json.loads(get("https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/tts-models"))
    a = next(a for a in rel["assets"] if a["name"] == "espeak-ng-data.zip")
    return [{"name": a["name"], "url": a["browser_download_url"],
             "sha256": a["digest"].removeprefix("sha256:"), "bytes": a["size"], "unzip": True}]


def silero_vad():
    """Silero VAD (MIT), which detects when someone stops talking (added in M4)."""
    rel = json.loads(get("https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/asr-models"))
    a = next(a for a in rel["assets"] if a["name"] == "silero_vad.onnx")
    return [{"name": a["name"], "url": a["browser_download_url"],
             "sha256": a["digest"].removeprefix("sha256:"), "bytes": a["size"]}]


def whisper_lid():
    """Whisper tiny (MIT), which tells which language is spoken (added in M7). Only the
    encoder and decoder are needed for language identification, not the tokens."""
    return hf("csukuangfj/sherpa-onnx-whisper-tiny", ["tiny-encoder.int8.onnx", "tiny-decoder.int8.onnx"])


def voice(gender, piper_name, speaker=0):
    """Links a gender to a voice component. The component is named voice_<speaker name>."""
    return {"gender": gender, "component": "voice_" + piper_name.split("-")[1],
            "model": f"{piper_name}.onnx", "speaker": speaker}


PARAKEET = "parakeet-v3"


def voices_of(spec):
    """spec: (gender, piper voice name[, speaker id]) per voice. Several voices can share one
    model file (a multi-speaker voice), which then becomes one component."""
    components, voices = {}, []
    for gender, name, *speaker in spec:
        v = voice(gender, name, speaker[0] if speaker else 0)
        components.setdefault(v["component"], None)
        voices.append(v)
    return {c: tts(next(n for _, n, *_ in spec if "voice_" + n.split("-")[1] == c)) for c in components}, voices


def heard_by_parakeet(lang, name, spec):
    """A language the shared Parakeet model recognizes, once per sentence."""
    comps, voices = voices_of(spec)
    return {"lang": lang, "name": name, "version": 1, "recognizer": "per_sentence", "needs": [PARAKEET],
            "components": {"mt_to_en": mozilla(records, lang, "en"),
                           "mt_from_en": mozilla(records, "en", lang), **comps},
            "voices": voices}


def typed_only(lang, name, spec):
    """A language with translation and a voice but no offline speech recognizer: its speaker types."""
    comps, voices = voices_of(spec)
    return {"lang": lang, "name": name, "version": 1, "recognizer": "none",
            "components": {"mt_to_en": mozilla(records, lang, "en"),
                           "mt_from_en": mozilla(records, "en", lang), **comps},
            "voices": voices}


# Voices: rhasspy/piper-voices, licenses in docs/models.md. Genders by name and checked by
# pitch (tools/pitch_all.py in the scratch notes); a language with one voice uses it for both.
PARAKEET_LANGUAGES = [
    ("cs", "Čeština", [("male", "cs_CZ-jirka-medium")]),
    ("da", "Dansk", [("male", "da_DK-talesyntese-medium")]),
    ("el", "Ελληνικά", [("female", "el_GR-rapunzelina-low")]),
    ("fi", "Suomi", [("male", "fi_FI-harri-medium")]),
    ("hu", "Magyar", [("female", "hu_HU-anna-medium"), ("male", "hu_HU-imre-medium")]),
    ("it", "Italiano", [("female", "it_IT-paola-medium"), ("male", "it_IT-riccardo-x_low")]),
    ("lt", "Lietuvių", [("female", "lt_LT-reginute1-medium")]),
    ("lv", "Latviešu", [("male", "lv_LV-aivars-medium")]),
    ("nl", "Nederlands", [("female", "nl_BE-nathalie-medium"), ("male", "nl_BE-rdh-medium")]),
    ("pl", "Polski", [("female", "pl_PL-gosia-medium"), ("male", "pl_PL-darkman-medium")]),
    ("pt", "Português", [("male", "pt_BR-faber-medium")]),
    ("ro", "Română", [("male", "ro_RO-mihai-medium")]),
    ("sk", "Slovenčina", [("female", "sk_SK-lili-medium")]),
    ("sl", "Slovenščina", [("male", "sl_SI-artur-medium")]),
    # One model, several speakers: lada is 0, mykyta is 1 (its speaker_id_map).
    ("uk", "Українська", [("female", "uk_UA-ukrainian_tts-medium", 0), ("male", "uk_UA-ukrainian_tts-medium", 1)]),
]
TYPED_LANGUAGES = [
    ("ar", "العربية", [("male", "ar_JO-kareem-medium")]),
    ("ca", "Català", [("female", "ca_ES-upc_ona-medium"), ("male", "ca_ES-upc_pau-x_low")]),
    ("fa", "فارسی", [("male", "fa_IR-amir-medium")]),
    ("hi", "हिन्दी", [("female", "hi_IN-priyamvada-medium"), ("male", "hi_IN-pratham-medium")]),
    ("id", "Bahasa Indonesia", [("female", "id_ID-news_tts-medium")]),
    ("is", "Íslenska", [("female", "is_IS-salka-medium"), ("male", "is_IS-bui-medium")]),
    ("tr", "Türkçe", [("male", "tr_TR-dfki-medium")]),
    ("vi", "Tiếng Việt", [("female", "vi_VN-vais1000-medium")]),
]


records = json.loads(get(MOZ))["data"]
catalog = {
    "version": 1,
    "packs": [
        # English is always installed, so it carries what every language shares:
        # the espeak data for the voices, the VAD model that detects pauses and the
        # language identification model.
        {"lang": "en", "name": "English", "version": 4,
         "components": {"asr": asr("en"),
                        "espeak": espeak_data(),
                        "vad": silero_vad(),
                        "lid": whisper_lid(),
                        "voice_ljspeech": tts("en_US-ljspeech-medium"),
                        "voice_norman": tts("en_US-norman-medium")},
         "voices": [voice("female", "en_US-ljspeech-medium"),
                    voice("male", "en_US-norman-medium")]},
        {"lang": "es", "name": "Español", "version": 1,
         "components": {"asr": asr("es"),
                        "mt_to_en": mozilla(records, "es", "en", "2.0"),
                        "mt_from_en": mozilla(records, "en", "es", "2.1"),
                        # One model, two speakers: M is 0, F is 1 (its speaker_id_map).
                        "voice_sharvard": tts("es_ES-sharvard-medium")},
         "voices": [voice("female", "es_ES-sharvard-medium", speaker=1),
                    voice("male", "es_ES-sharvard-medium", speaker=0)]},
        {"lang": "de", "name": "Deutsch", "version": 1,
         "components": {"asr": asr("de"),
                        "mt_to_en": mozilla(records, "de", "en", "2.0"),
                        "mt_from_en": mozilla(records, "en", "de", "2.1"),
                        "voice_kerstin": tts("de_DE-kerstin-low"),
                        "voice_thorsten": tts("de_DE-thorsten-medium")},
         "voices": [voice("female", "de_DE-kerstin-low"),
                    voice("male", "de_DE-thorsten-medium")]},
        {"lang": "fr", "name": "Français", "version": 1,
         "components": {"asr": asr("fr"),
                        "mt_to_en": mozilla(records, "fr", "en", "2.0"),
                        "mt_from_en": mozilla(records, "en", "fr", "2.0"),
                        # One model, two speakers: jessica is 0, pierre is 1 (its speaker_id_map).
                        "voice_upmc": tts("fr_FR-upmc-medium")},
         "voices": [voice("female", "fr_FR-upmc-medium", speaker=0),
                    voice("male", "fr_FR-upmc-medium", speaker=1)]},
        # No streaming recognizer exists for Swedish, so its words appear after each sentence.
        # Version 2 moved the recognizer into the shared Parakeet model (see "shared" below).
        {"lang": "sv", "name": "Svenska", "version": 2, "recognizer": "per_sentence",
         "needs": [PARAKEET],
         "components": {"mt_to_en": mozilla(records, "sv", "en", "1.0"),
                        "mt_from_en": mozilla(records, "en", "sv", "1.0"),
                        # Genders checked by pitch: lisa about 190 Hz, nst about 77 Hz.
                        "voice_lisa": tts("sv_SE-lisa-medium"),
                        "voice_nst": tts("sv_SE-nst-medium")},
         "voices": [voice("female", "sv_SE-lisa-medium"),
                    voice("male", "sv_SE-nst-medium")]},
    ] + [heard_by_parakeet(*p) for p in PARAKEET_LANGUAGES]
      + [typed_only(*p) for p in TYPED_LANGUAGES],
    # Models several packs use, downloaded once with the first language that needs them.
    "shared": [
        {"lang": PARAKEET, "name": "Speech recognition (Parakeet, 25 languages)", "version": 1,
         "components": {"asr": parakeet()}},
    ],
}
path = pathlib.Path(__file__).resolve().parent.parent / "catalog.json"
# A pack whose version did not change is copied from the current file, so its pinned
# links (and the phones that installed it) are not disturbed by a newer upstream commit.
if path.exists():
    current = json.loads(path.read_text(encoding="utf-8"))
    for key in ("packs", "shared"):
        old = {p["lang"]: p for p in current.get(key, [])}
        catalog[key] = [old[p["lang"]] if old.get(p["lang"], {}).get("version") == p["version"] else p
                        for p in catalog[key]]
path.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
for p in catalog["packs"] + catalog["shared"]:
    total = sum(f["bytes"] for files in p["components"].values() for f in files)
    print(p["lang"], f"{total / 1e6:.1f} MB")
