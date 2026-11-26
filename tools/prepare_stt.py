"""Prepare the pinned Vietnamese recognizer and bundled offline model for Android."""
import argparse
import hashlib
import shutil
import tarfile
import zipfile
from pathlib import Path


AAR = "sherpa-onnx-1.12.35.aar"
MODEL = "sherpa-onnx-zipformer-vi-30M-int8-2026-02-09"
FILES = ("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt")
ROOT = Path(__file__).resolve().parents[1]


def checked(directory, name, digest):
    path = directory / name
    with path.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != digest:
            raise ValueError(f"SHA-256 mismatch: {path}")
    return path


def prepare(directory):
    aar = checked(directory, AAR, "43cfb818461da559016bd10647c95192f4683c02792b9d9116aba30e2324858e")
    archive = checked(directory, MODEL + ".tar.bz2", "da8b637947091829d7ee9eda23da2a4ec7caa399233a3f4e34eb719fb2ea6b9b")
    with zipfile.ZipFile(aar) as runtime:
        for abi in ("x86_64", "arm64-v8a"):
            runtime.getinfo(f"jni/{abi}/libsherpa-onnx-jni.so")
    output = ROOT / "local-poc"
    assets = output / "assets" / "zipformer-vi"
    assets.mkdir(parents=True, exist_ok=True)
    with tarfile.open(archive, "r:bz2") as model:
        for name in FILES:
            member = model.getmember(f"{MODEL}/{name}")
            if not member.isfile() or member.size == 0:
                raise ValueError(f"Invalid model component: {name}")
            with model.extractfile(member) as src, (assets / name).open("wb") as dest:
                shutil.copyfileobj(src, dest)
    shutil.copyfile(aar, output / AAR)
    print(f"Prepared both Android ABIs and four model components under {output}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("downloads", nargs="?", type=Path, default=Path.home() / "Downloads")
    args = parser.parse_args()
    try:
        prepare(args.downloads)
    except (OSError, ValueError, KeyError, tarfile.TarError, zipfile.BadZipFile) as error:
        parser.exit(1, f"{error}\n")
