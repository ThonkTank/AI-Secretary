"""Atomically stage the pinned weights in generated assets. Only the build needs network."""
import hashlib
import os
from pathlib import Path
import shutil
import sys
import tempfile
from urllib.request import urlopen
from model_contract import load


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def stage(cache, target, contract):
    cache.mkdir(parents=True, exist_ok=True)
    model = cache / contract.sha256
    if (not model.is_file() or model.stat().st_size != contract.size_bytes
            or digest(model) != contract.sha256):
        download = tempfile.NamedTemporaryFile(dir=cache, delete=False)
        partial = Path(download.name)
        try:
            with download:
                with urlopen(contract.url, timeout=120) as source:
                    shutil.copyfileobj(source, download, length=1024 * 1024)
            if partial.stat().st_size != contract.size_bytes or digest(partial) != contract.sha256:
                raise ValueError("Downloaded assistant model checksum mismatch")
            os.replace(partial, model)
        finally:
            partial.unlink(missing_ok=True)
    target.mkdir(parents=True, exist_ok=True)
    partial = None
    try:
        with tempfile.NamedTemporaryFile(dir=target, delete=False) as output:
            partial = Path(output.name)
            with model.open("rb") as source:
                shutil.copyfileobj(source, output, length=1024 * 1024)
        if partial.stat().st_size != contract.size_bytes:
            raise ValueError("Staged assistant model size mismatch")
        os.replace(partial, target / contract.filename)
        # This directory contains generated assets only. Shared cache entries remain reusable.
        for stale in target.glob("*.gguf"):
            if stale.name != contract.filename:
                stale.unlink()
    finally:
        if partial is not None:
            partial.unlink(missing_ok=True)


if __name__ == "__main__":
    stage(Path(sys.argv[1]), Path(sys.argv[2]) / "assistant", load(sys.argv[3]))
