"""The installed model identity shared by its build and APK verification."""
from dataclasses import dataclass
from pathlib import Path
import re

DESCRIPTOR = Path(__file__).resolve().parents[2] / "assistant-runtime/model.properties"


@dataclass(frozen=True)
class Model:
    filename: str
    size_bytes: int
    sha256: str
    source_repository: str
    source_revision: str

    @property
    def url(self):
        return (f"https://huggingface.co/{self.source_repository}/resolve/"
                f"{self.source_revision}/{self.filename}?download=true")


def load(path=DESCRIPTOR):
    values = {}
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        key, separator, value = line.partition("=")
        if not separator or key in values or key != key.strip() or value != value.strip():
            raise ValueError("Invalid or duplicate model property")
        values[key] = value
    patterns = {
        "filename": r"[A-Za-z0-9][A-Za-z0-9._-]*\.gguf",
        "sizeBytes": r"[1-9][0-9]*",
        "sha256": r"[0-9a-f]{64}",
        "sourceRepository": r"[A-Za-z0-9_-]+/[A-Za-z0-9._-]+",
        "sourceRevision": r"[0-9a-f]{40}",
    }
    if set(values) != set(patterns) or any(
            re.fullmatch(pattern, values[key]) is None for key, pattern in patterns.items()):
        raise ValueError("Invalid model descriptor")
    return Model(values["filename"], int(values["sizeBytes"]), values["sha256"],
                 values["sourceRepository"], values["sourceRevision"])
