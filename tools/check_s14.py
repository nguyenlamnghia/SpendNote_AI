"""Check the classifier split, parser answer key and reserved WAV recordings."""

import csv
import hashlib
import json
import re
import struct
import unicodedata
import wave
from collections import Counter
from datetime import date
from pathlib import Path

DATA = Path(__file__).resolve().parents[1] / "datasets"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def normalized(text):
    return " ".join(re.findall(r"\w+", unicodedata.normalize("NFC", text).casefold()))


def check_classifier(categories):
    counts = Counter()
    groups = {}
    descriptions = set()
    with (DATA / "classifier.csv").open(encoding="utf-8", newline="") as source:
        for row in csv.DictReader(source):
            group, split, label = row["group_id"], row["split"], row["category_id"]
            text = normalized(row["text"])
            require(group and label in categories and split in {"train", "val", "test"}, row)
            require(text and text not in descriptions, f"Empty/duplicate description: {text}")
            require(groups.setdefault(group, (split, label)) == (split, label), f"Mixed group: {group}")
            descriptions.add(text)
            counts[split, label] += 1
    require(800 <= len(descriptions) <= 1000, "Unexpected corpus size")
    for split in ("train", "val", "test"):
        sizes = [counts[split, label] for label in categories]
        require(min(sizes) > 0 and len(set(sizes)) == 1, f"Unbalanced split: {split} {sizes}")
        print(f"{split}: {sum(sizes)} descriptions ({sizes[0]} per category)")
    print(f"{len(groups)} groups, each in a single split")
    return descriptions


def check_parser(design):
    gold = json.loads((DATA / "parser_gold.json").read_text(encoding="utf-8"))
    require(gold["referenceDate"] == "2026-03-01" and gold["timeZone"] == "Asia/Ho_Chi_Minh",
            "Unexpected parser reference date or timezone")
    cases = gold["cases"]
    inputs = {normalized(case["input"]) for case in cases}
    require(len(cases) == len(inputs) == len({c["id"] for c in cases}) == 25, "Expected 25 unique cases")
    examples = re.findall(r'^\| “([^”]+)” \|', design, flags=re.MULTILINE)
    require(len(examples) == 8 and all(normalized(s) in inputs for s in examples), "Missing DESIGN example")
    for case in cases:
        require(case["expected"], case["id"])
        for item in case["expected"]:
            amount, day = item["amountVnd"], item["expenseDate"]
            require(item["description"].strip(), case["id"])
            require(amount is None or (type(amount) is int and amount > 0), case["id"])
            if day is not None:
                date.fromisoformat(day)
            missing = {k for k in ("amountVnd", "expenseDate") if item[k] is None}
            require(set(item["needsConfirmation"]) == missing, case["id"])
    print("25 parser cases, including all 8 DESIGN examples")
    return inputs


def read_pcm(path):
    with wave.open(str(path), "rb") as wav:
        require((wav.getnchannels(), wav.getframerate(), wav.getsampwidth(), wav.getcomptype())
                == (1, 16000, 2, "NONE"), f"{path.name}: expected mono 16 kHz PCM16")
        frames = wav.getnframes()
        pcm = wav.readframes(frames)
        require(frames and len(pcm) == frames * 2, f"{path.name}: empty/truncated WAV")
        return pcm


def check_holdout(categories, other_texts):
    folder = DATA / "holdout"
    samples = json.loads((folder / "manifest.json").read_text(encoding="utf-8"))
    names = {sample["file"] for sample in samples}
    prompts = {normalized(sample["prompt"]) for sample in samples}
    require(len(samples) == len(names) == len(prompts) == 8, "Expected 8 distinct holdout samples")
    require(not prompts & other_texts, "Holdout prompt reused in text sets")
    require({p.name for p in folder.glob("*.wav")} <= names, "Unlisted holdout WAV")
    hashes = {hashlib.sha256(read_pcm(p)).digest() for p in (DATA / "audio_samples").glob("*.wav")}
    missing = []
    for sample in samples:
        name = sample["file"]
        require(re.fullmatch(r"h0[1-8]\.wav", name), name)
        require(sample["expected"], name)
        for item in sample["expected"]:
            require(item["categoryId"] in categories and type(item["amountVnd"]) is int
                    and item["amountVnd"] > 0, name)
        path = folder / name
        if not path.is_file():
            missing.append(name)
            continue
        pcm = read_pcm(path)
        digest = hashlib.sha256(pcm).digest()
        require(digest not in hashes, f"{name}: duplicate audio")
        hashes.add(digest)
        peak = max(abs(value) for (value,) in struct.iter_unpack("<h", pcm))
        require(peak > 64, f"{name}: very weak microphone signal")
        print(f"{name}: {len(pcm) / 32000:.2f} s, peak {peak}")
    require(not missing, "Missing holdout recordings: " + ", ".join(missing))
    print("8 distinct holdout WAVs")


def main():
    design = (DATA.parent / "docs" / "DESIGN.md").read_text(encoding="utf-8")
    categories = json.loads((DATA / "categories.json").read_text(encoding="utf-8"))
    labels = {c["id"]: c["label"] for c in categories}
    rows = re.findall(r"^\| ([a-z]+) \| ([^|]+?) \| ([a-z]+) \| ([^|]+?) \|$", design, re.MULTILINE)
    design_labels = dict(pair for a, b, c, d in rows for pair in ((a, b), (c, d)))
    require(len(categories) == len(labels) == 8 and labels == design_labels, "Category IDs or labels differ")
    descriptions = check_classifier(labels)
    inputs = check_parser(design)
    check_holdout(labels, descriptions | inputs)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, EOFError, wave.Error) as error:
        raise SystemExit(str(error))
