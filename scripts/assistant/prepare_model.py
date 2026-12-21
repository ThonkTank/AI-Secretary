"""Stage the pinned Qwen weights in generated assets. Only the build needs network."""
import hashlib
import os
from pathlib import Path
import shutil
import sys
import tempfile
from urllib.request import urlopen

NAME = "Qwen3.5-0.8B-Q6_K.gguf"
REVISION = "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0"
SHA256 = "8408c5c222111cec253682b49eece2a02ed641ded68490001ec4ee160e71098e"
URL = f"https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/{REVISION}/{NAME}?download=true"


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def stage(cache, target):
    cache.mkdir(parents=True, exist_ok=True)
    model = cache / SHA256
    if not model.exists() or digest(model) != SHA256:
        download = tempfile.NamedTemporaryFile(dir=cache, delete=False)
        partial = Path(download.name)
        try:
            with download:
                with urlopen(URL, timeout=120) as source:
                    shutil.copyfileobj(source, download, length=1024 * 1024)
            if digest(partial) != SHA256:
                raise ValueError("Downloaded assistant model checksum mismatch")
            os.replace(partial, model)
        finally:
            partial.unlink(missing_ok=True)
    target.mkdir(parents=True, exist_ok=True)
    (target / "Qwen3-0.6B-Q8_0.gguf").unlink(missing_ok=True)
    shutil.copyfile(model, target / NAME)


if __name__ == "__main__":
    stage(Path(sys.argv[1]), Path(sys.argv[2]) / "assistant")
