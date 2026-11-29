"""Stage the pinned Qwen weights in generated assets. Only the build needs network."""
import hashlib
import os
from pathlib import Path
import shutil
import sys
import tempfile
from urllib.request import urlopen

NAME = "Qwen3-0.6B-Q8_0.gguf"
REVISION = "23749fefcc72300e3a2ad315e1317431b06b590a"
SHA256 = "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031"
URL = f"https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/{REVISION}/{NAME}?download=true"


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def stage(cache, target):
    cache.mkdir(parents=True, exist_ok=True)
    model = cache / SHA256
    if not model.exists() or digest(model) != SHA256:
        with tempfile.NamedTemporaryFile(dir=cache, delete=False) as download:
            partial = Path(download.name)
            try:
                with urlopen(URL, timeout=120) as source:
                    shutil.copyfileobj(source, download, length=1024 * 1024)
                download.flush()
                if digest(partial) != SHA256:
                    raise ValueError("Downloaded assistant model checksum mismatch")
                os.replace(partial, model)
            finally:
                partial.unlink(missing_ok=True)
    target.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(model, target / NAME)


if __name__ == "__main__":
    stage(Path(sys.argv[1]), Path(sys.argv[2]) / "assistant")
