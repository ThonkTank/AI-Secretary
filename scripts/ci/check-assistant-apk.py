"""Verify the bundled inference runtime, weights, and the remaining application separately."""
import argparse
import hashlib
from pathlib import Path
import sys
from zipfile import ZipFile, ZIP_STORED

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "assistant"))
from model_contract import load

MIB = 1024 * 1024


def check(apk, app_budget, contract=None):
    contract = contract or load()
    total = apk.stat().st_size
    with ZipFile(apk) as package:
        models = [entry for entry in package.infolist()
                  if entry.filename.startswith("assets/assistant/") and entry.filename.endswith(".gguf")]
        if len(models) != 1 or models[0].filename != "assets/assistant/" + contract.filename:
            raise ValueError("Expected exactly the pinned assistant model")
        model = models[0]
        if model.compress_type != ZIP_STORED or model.file_size != contract.size_bytes:
            raise ValueError("Expected the uncompressed pinned assistant model")
        with package.open(model) as content:
            if hashlib.file_digest(content, "sha256").hexdigest() != contract.sha256:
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
