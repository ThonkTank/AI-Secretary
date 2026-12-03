"""Read the application database version from Room's versioned schema exports."""
from collections.abc import Iterable
import json
from pathlib import Path
import re


def latest_export(paths: Iterable[str | Path]) -> Path:
    exports = [p for p in map(Path, paths) if re.fullmatch(r"[1-9][0-9]*\.json", p.name)]
    if not exports or len({p.parent for p in exports}) != 1:
        raise ValueError("Expected Room exports for exactly one application database")
    return max(exports, key=lambda p: int(p.stem))


def database_version(path: Path, document: dict) -> int:
    version = document["database"]["version"]
    if document.get("formatVersion") != 1 or type(version) is not int or str(version) != path.stem:
        raise ValueError(f"Room schema version does not match {path}")
    return version


def local_schema_version(directory: Path) -> int:
    path = latest_export(directory.glob("*/*.json"))
    return database_version(path, json.loads(path.read_text(encoding="utf-8")))
