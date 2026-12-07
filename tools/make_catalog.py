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


def mozilla(records, src, dst, version):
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
        {"lang": "sv", "name": "Svenska", "version": 1, "recognizer": "per_sentence",
         "components": {"asr": parakeet(),
                        "mt_to_en": mozilla(records, "sv", "en", "1.0"),
                        "mt_from_en": mozilla(records, "en", "sv", "1.0"),
                        # Genders checked by pitch: lisa about 190 Hz, nst about 77 Hz.
                        "voice_lisa": tts("sv_SE-lisa-medium"),
                        "voice_nst": tts("sv_SE-nst-medium")},
         "voices": [voice("female", "sv_SE-lisa-medium"),
                    voice("male", "sv_SE-nst-medium")]},
    ],
}
path = pathlib.Path(__file__).resolve().parent.parent / "catalog.json"
# A pack whose version did not change is copied from the current file, so its pinned
# links (and the phones that installed it) are not disturbed by a newer upstream commit.
if path.exists():
    old = {p["lang"]: p for p in json.loads(path.read_text(encoding="utf-8"))["packs"]}
    catalog["packs"] = [old[p["lang"]] if old.get(p["lang"], {}).get("version") == p["version"] else p
                        for p in catalog["packs"]]
path.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
for p in catalog["packs"]:
    total = sum(f["bytes"] for files in p["components"].values() for f in files)
    print(p["lang"], f"{total / 1e6:.1f} MB")
