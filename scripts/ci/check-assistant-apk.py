"""Verify the bundled inference runtime, weights, and the remaining application separately."""
import argparse
import hashlib
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED

MODEL = "assets/assistant/Qwen3-0.6B-Q8_0.gguf"
MODEL_SHA = "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031"
MIB = 1024 * 1024


def check(apk, app_budget):
    total = apk.stat().st_size
    with ZipFile(apk) as package:
        model = package.getinfo(MODEL)
        if model.compress_type != ZIP_STORED or model.file_size != 639446688:
            raise ValueError("Expected the uncompressed official Qwen model")
        with package.open(model) as content:
            if hashlib.file_digest(content, "sha256").hexdigest() != MODEL_SHA:
                raise ValueError("Wrong assistant model checksum")
        libraries = [entry for entry in package.infolist() if entry.filename.startswith("lib/")]
        abis = {entry.filename.split("/")[1] for entry in libraries
                if entry.filename.endswith("/libautosecretary_assistant.so")}
        if abis != {"armeabi-v7a", "arm64-v8a", "x86", "x86_64"}:
            raise ValueError(f"Incomplete assistant runtime: {abis}")
        native = sum(entry.compress_size for entry in libraries)
        rest = total - model.compress_size - native
        print(f"{apk}: total={total}, weights={model.file_size}, native={native}, app={rest}")
        if total > 768 * MIB or native > 96 * MIB or rest > app_budget * MIB:
            raise ValueError("APK size budget exceeded")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("app_budget", type=int)
    args = parser.parse_args()
    check(args.apk, args.app_budget)
