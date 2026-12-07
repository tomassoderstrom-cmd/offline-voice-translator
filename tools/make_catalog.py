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


def tts(voice):
    return hf(f"csukuangfj/vits-piper-{voice}", [f"{voice}.onnx", "tokens.txt"])


records = json.loads(get(MOZ))["data"]
catalog = {
    "version": 1,
    "packs": [
        {"lang": "en", "name": "English", "version": 1,
         "components": {"asr": asr("en"), "tts": tts("en_US-ljspeech-medium")}},
        {"lang": "es", "name": "Español", "version": 1,
         "components": {"asr": asr("es"),
                        "mt_to_en": mozilla(records, "es", "en", "2.0"),
                        "mt_from_en": mozilla(records, "en", "es", "2.1"),
                        "tts": tts("es_ES-davefx-medium")}},
    ],
}
path = pathlib.Path(__file__).resolve().parent.parent / "catalog.json"
path.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
for p in catalog["packs"]:
    total = sum(f["bytes"] for files in p["components"].values() for f in files)
    print(p["lang"], f"{total / 1e6:.1f} MB")
