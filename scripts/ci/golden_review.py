#!/usr/bin/env python3
"""Collect golden diagnostics and explicitly accept individual reviewed PNGs."""
from __future__ import annotations

import argparse
import csv
from datetime import datetime, timezone
import hashlib
import html
import json
import math
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import struct
import subprocess
import sys
import time
from urllib.parse import quote
import uuid
import xml.etree.ElementTree as ET


SCHEMA_VERSION = 1
BASELINES = "app/src/test/resources/golden"
REGISTER = "app/src/test/resources/golden-risks.tsv"
REPORTS = "app/build/reports/goldens"
READ_ONLY = ("task-editor/", "all-tasks/", "step-editor/")
STATUSES = {"matched", "mismatch", "missing", "unreadable"}
GENERATED_PARTS = {"build", ".gradle", ".kotlin", ".cxx", "__pycache__"}
SHA256 = re.compile(r"[0-9a-f]{64}")


class ReviewError(ValueError):
    pass


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def json_bytes(value: object) -> bytes:
    return (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")


def read_json(path: Path) -> dict:
    def unique(pairs):
        value = {}
        for key, item in pairs:
            if key in value:
                raise ReviewError(f"Duplicate JSON key: {key}")
            value[key] = item
        return value

    try:
        value = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)
    except (OSError, UnicodeError, json.JSONDecodeError) as error:
        raise ReviewError(f"Cannot read {path.name}: {error}") from error
    if not isinstance(value, dict):
        raise ReviewError(f"Expected a JSON object in {path.name}")
    return value


def canonical(value: object, *, png: bool = False) -> str:
    if (not isinstance(value, str) or not value or value != value.strip()
            or "\\" in value or any(ord(char) < 32 for char in value)
            or value.startswith("/") or ":" in value
            or any(part in {"", ".", ".."} for part in value.split("/"))
            or PurePosixPath(value).as_posix() != value
            or (png and not value.endswith(".png"))):
        raise ReviewError(f"Invalid relative path: {value!r}")
    return value


def safe_path(root: Path, relative: object, *, png: bool = False) -> Path:
    path = root
    for part in canonical(relative, png=png).split("/"):
        path /= part
        if path.is_symlink():
            raise ReviewError(f"Symlink is not a review path: {relative}")
    if not path.resolve().is_relative_to(root.resolve()):
        raise ReviewError(f"Path leaves its allowed directory: {relative}")
    return path


def git(repo: Path, *arguments: str) -> bytes:
    try:
        return subprocess.check_output(["git", *arguments], cwd=repo, stderr=subprocess.PIPE)
    except (OSError, subprocess.SubprocessError) as error:
        raise ReviewError("Source identity requires a readable Git working tree") from error


def source_path(path: str) -> bool:
    return not (path == BASELINES or path.startswith(BASELINES + "/")
                or any(part in GENERATED_PARTS for part in PurePosixPath(path).parts)
                or path.endswith((".pyc", ".pyo")))


def source_snapshot(repo: Path) -> dict:
    """Hash index and effective source bytes; commit names are informational only."""
    index = []
    for entry in git(repo, "ls-files", "--stage", "-z").split(b"\0"):
        if not entry:
            continue
        metadata, raw_path = entry.split(b"\t", 1)
        path = raw_path.decode("utf-8")
        if source_path(path):
            index.append((path, metadata.decode("ascii")))
    paths = {part.decode("utf-8") for part in git(
        repo, "ls-files", "--cached", "--others", "--exclude-standard", "-z").split(b"\0") if part}
    effective = []
    for name in sorted(paths):
        if not source_path(name):
            continue
        path = safe_path(repo, name)
        if not path.exists():
            effective.append((name, "missing", None))
        elif path.is_file():
            effective.append((name, "executable" if path.stat().st_mode & stat.S_IXUSR else "file",
                              digest(path.read_bytes())))
        else:
            raise ReviewError(f"Unsupported source input: {name}")
    fingerprint = digest(json_bytes({"index": sorted(index), "working_tree": effective}))
    return {
        "revision": git(repo, "rev-parse", "HEAD").decode().strip(),
        "tree": git(repo, "rev-parse", "HEAD^{tree}").decode().strip(),
        "fingerprint": fingerprint,
        "dirty": bool(git(repo, "status", "--porcelain", "--untracked-files=normal").strip()),
    }


def write_json(path: Path, value: object) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".tmp")
    if temporary.is_symlink():
        raise ReviewError("Refusing a symlink temporary file")
    temporary.write_bytes(json_bytes(value))
    temporary.replace(path)


def begin(repo: Path, reports: Path) -> dict:
    owned = safe_path(repo, REPORTS)
    if reports.absolute() != owned.absolute():
        raise ReviewError(f"begin only clears the owned directory {REPORTS}")
    snapshot = source_snapshot(repo)
    if reports.exists():
        shutil.rmtree(reports)
    run = {"schema_version": SCHEMA_VERSION, "run_id": uuid.uuid4().hex,
           "started_at": datetime.now(timezone.utc).isoformat(),
           "started_at_ns": time.time_ns(), "source": snapshot}
    write_json(reports / "review/run.json", run)
    return run


def read_run(reports: Path) -> dict:
    run = read_json(safe_path(reports, "review/run.json"))
    if (run.get("schema_version") != SCHEMA_VERSION
            or not isinstance(run.get("run_id"), str)
            or not re.fullmatch(r"[0-9a-f]{32}", run["run_id"])
            or type(run.get("started_at_ns")) is not int
            or not isinstance(run.get("source"), dict)
            or not SHA256.fullmatch(str(run["source"].get("fingerprint", "")))):
        raise ReviewError("Invalid golden run marker")
    return run


def risks(repo: Path) -> dict:
    result = {}
    try:
        with safe_path(repo, REGISTER).open(encoding="utf-8", newline="") as stream:
            for row in csv.DictReader(stream, delimiter="\t"):
                path = canonical(row.get("path"))
                if path in result or not row.get("risk_id") or not row.get("risk", "").strip():
                    raise ReviewError("Invalid or duplicated golden risk registration")
                result[path] = {"id": row["risk_id"], "description": row["risk"].strip()}
    except OSError as error:
        raise ReviewError("Cannot read the golden risk register") from error
    return result


def artifact(reports: Path, value: object, *, required: bool = False) -> dict | None:
    if value is None and not required:
        return None
    if not isinstance(value, dict) or set(value) != {"path", "sha256"}:
        raise ReviewError("Missing or invalid golden artifact metadata")
    path = safe_path(reports, value["path"], png=True)
    if not SHA256.fullmatch(str(value["sha256"])) or not path.is_file():
        raise ReviewError(f"Missing golden artifact: {value['path']}")
    if digest(path.read_bytes()) != value["sha256"]:
        raise ReviewError(f"Golden artifact changed: {value['path']}")
    return value


def record(reports: Path, path: Path, run: dict) -> dict:
    value = read_json(path)
    if value.get("schema_version") != SCHEMA_VERSION or value.get("run_id") != run["run_id"]:
        raise ReviewError(f"Stale or unsupported comparison record: {path.name}")
    canonical(value.get("id"), png=True)
    if (value.get("status") not in STATUSES or type(value.get("update_allowed")) is not bool
            or not isinstance(value.get("test_class"), str) or not value["test_class"]):
        raise ReviewError(f"Invalid comparison metadata: {path.name}")
    status = value["status"]
    baseline_hash = value.get("baseline_sha256")
    if status == "missing":
        if baseline_hash is not None or value.get("expected") is not None:
            raise ReviewError("A missing reference must have no expected image or baseline hash")
    elif status == "unreadable" and baseline_hash is None:
        if value.get("expected") is not None:
            raise ReviewError("Unavailable reference bytes cannot have an expected artifact")
    elif not SHA256.fullmatch(str(baseline_hash)):
        raise ReviewError("Existing references require an exact baseline hash")
    artifact(reports, value.get("actual"), required=True)
    artifact(reports, value.get("expected"), required=baseline_hash is not None)
    artifact(reports, value.get("diff"), required=status == "mismatch")
    if status != "mismatch" and value.get("diff") is not None:
        raise ReviewError("Only mismatches can have a difference image")
    if value.get("expected") and value["expected"]["sha256"] != baseline_hash:
        raise ReviewError("Expected image is not the original baseline bytes")
    for key in ("actual_width", "actual_height"):
        if type(value.get(key)) is not int or value[key] <= 0:
            raise ReviewError(f"Invalid {key}")
    for key in ("expected_width", "expected_height"):
        dimension = value.get(key)
        if status in {"matched", "mismatch"}:
            if type(dimension) is not int or dimension <= 0:
                raise ReviewError(f"Invalid {key}")
        elif dimension is not None:
            raise ReviewError(f"Unexpected {key} for {status}")
    if type(value.get("channel_tolerance")) is not int or not 0 <= value["channel_tolerance"] <= 255:
        raise ReviewError("Invalid channel tolerance")
    for key in ("maximum_changed_ratio", "changed_ratio"):
        number = value.get(key)
        if key == "changed_ratio" and status in {"missing", "unreadable"} and number is None:
            continue
        if type(number) not in {float, int} or not math.isfinite(number) or not 0 <= number <= 1:
            raise ReviewError(f"Invalid {key}")
    if status in {"matched", "mismatch"}:
        same_size = (value["expected_width"], value["expected_height"]) == (
            value["actual_width"], value["actual_height"])
        mismatch = not same_size or value["changed_ratio"] > value["maximum_changed_ratio"]
        if mismatch != (status == "mismatch"):
            raise ReviewError("Comparison status contradicts its measured difference")
    return value


def junit_summary(directories: list[Path], run: dict | None) -> dict:
    summary = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0,
               "classes": [], "files": 0, "stale_files": 0, "problems": []}
    classes = set()
    seen = set()
    for directory in directories:
        for path in sorted(directory.glob("TEST-*.xml")):
            if path.resolve() in seen:
                continue
            seen.add(path.resolve())
            if run is None or path.stat().st_mtime_ns < run["started_at_ns"]:
                summary["stale_files"] += 1
                continue
            try:
                raw = path.read_bytes()
                if b"<!DOCTYPE" in raw or b"<!ENTITY" in raw:
                    raise ValueError("JUnit XML may not declare entities")
                root = ET.fromstring(raw)
                if root.tag not in {"testsuite", "testsuites"}:
                    raise ValueError("Expected JUnit testsuite XML")
                cases = list(root.iter("testcase"))
                if not cases:
                    raise ValueError("JUnit report contains no executed test cases")
                summary["files"] += 1
                for case in cases:
                    summary["tests"] += 1
                    summary["failures"] += case.find("failure") is not None
                    summary["errors"] += case.find("error") is not None
                    skipped = case.find("skipped") is not None
                    summary["skipped"] += skipped
                    if not skipped and case.get("classname"):
                        classes.add(case.attrib["classname"])
                # Suite-level failures also count when a broken reporter omitted the
                # corresponding child element. Never let a nominally green task hide them.
                for suite in root.iter("testsuite"):
                    children = suite.findall("testcase")
                    for key, element in (("failures", "failure"), ("errors", "error")):
                        declared = int(suite.get(key, "0"))
                        if declared < 0:
                            raise ValueError(f"Negative JUnit {key}")
                        observed = sum(case.find(element) is not None for case in children)
                        summary[key] += max(0, declared - observed)
            except (OSError, ValueError, ET.ParseError) as error:
                summary["problems"].append(f"{path.name}: {error}")
    summary["classes"] = sorted(classes)
    return summary


def report(repo: Path, reports: Path, junit: list[Path], outcome: str,
           run_id: str | None) -> dict:
    problems = []
    run = None
    current = run_id is not None
    try:
        run = read_run(reports)
        if current and run_id != run["run_id"]:
            raise ReviewError("Requested run does not match the diagnostic run marker")
    except ReviewError as error:
        if current:
            problems.append(str(error))
    if outcome in {"passed", "failed"} and not current:
        problems.append("A completed test task requires its exact run ID")
    registry = risks(repo)
    comparisons = []
    ids = set()
    if run is not None:
        for path in sorted(reports.rglob("*.json")):
            relative = path.relative_to(reports).as_posix()
            if relative.startswith("review/"):
                continue
            try:
                safe_path(reports, relative)
                value = record(reports, path, run)
                if value["id"] in ids:
                    raise ReviewError(f"Duplicate comparison identity: {value['id']}")
                ids.add(value["id"])
                comparisons.append({**value, "risk": registry.get(value["id"]),
                                    "record": {"path": relative, "sha256": digest(path.read_bytes())}})
            except ReviewError as error:
                problems.append(str(error))
    summary = junit_summary(junit, run if current else None)
    problems.extend(summary["problems"])
    if current and run:
        try:
            if source_snapshot(repo)["fingerprint"] != run["source"]["fingerprint"]:
                problems.append("Source inputs changed after this test run began")
        except ReviewError as error:
            problems.append(str(error))
        for value in comparisons:
            if value["test_class"] not in summary["classes"]:
                problems.append(f"No current executed JUnit case for {value['test_class']}")
    if problems:
        result = "invalid"
    elif outcome == "skipped":
        result = "skipped"
    elif not current or outcome == "incomplete" or summary["tests"] == summary["skipped"]:
        result = "incomplete"
    elif outcome == "failed" or summary["failures"] or summary["errors"]:
        result = "failed"
    elif any(value["status"] != "matched" for value in comparisons):
        result = "failed"
    elif not comparisons:
        result = "no-goldens"
    else:
        result = "passed"
    manifest = {"schema_version": SCHEMA_VERSION, "run": run, "current_run": current,
                "test_outcome": outcome, "result": result, "junit": summary,
                "problems": problems, "comparisons": comparisons}
    write_json(safe_path(reports, "review/manifest.json"), manifest)
    safe_path(reports, "review/index.html").write_text(render_html(manifest), encoding="utf-8")
    return manifest


def render_html(manifest: dict) -> str:
    escape = html.escape
    def card(value):
        risk = value.get("risk")
        label = f"{risk['id']}: {risk['description']}" if risk else "Kein Eintrag im Risikoregister"
        writable = value["update_allowed"] and not value["id"].startswith(READ_ONLY)
        if not writable:
            policy = "Schreibgeschützte Referenz"
        elif value["status"] == "matched":
            policy = "Keine Übernahme erforderlich"
        elif value["status"] == "unreadable":
            policy = "Nicht übernehmbar: Referenz unlesbar"
        elif not risk:
            policy = "Nicht übernehmbar: Risiko nicht registriert"
        elif (not manifest["current_run"] or manifest["result"] not in {"passed", "failed"}
              or manifest["problems"]):
            policy = "Frischer gültiger Vergleich erforderlich"
        else:
            policy = "Einzeln übernehmbar"
        images = []
        for key, title in (("expected", "Vorher"), ("actual", "Nachher"), ("diff", "Differenz")):
            item = value.get(key)
            if item:
                url = "../" + quote(item["path"], safe="/")
                content = f'<a href="{escape(url)}"><img src="{escape(url)}" alt="{title}: {escape(value["id"])}"></a>'
            else:
                content = "<p>Nicht vorhanden</p>"
            images.append(f"<figure><figcaption>{title}</figcaption>{content}</figure>")
        dimensions = (f"{value.get('expected_width') or '—'} × {value.get('expected_height') or '—'}"
                      f" → {value['actual_width']} × {value['actual_height']}")
        ratio = value.get("changed_ratio")
        ratio_text = "nicht berechnet" if ratio is None else f"{ratio:.4%}"
        return (f'<article><h2>{escape(value["id"])}</h2><p>{escape(label)}</p>'
                f'<p>Test: <code>{escape(value["test_class"])}</code></p>'
                f'<p><strong>{escape(value["status"])}</strong> · {policy} · {dimensions}</p>'
                f'<p>Abweichung: {ratio_text}; vorhandene Grenze: {value["maximum_changed_ratio"]:.4%}; '
                f'Kanaltoleranz: {value["channel_tolerance"]}. Differenzbilder zeigen den gemeinsamen Bildbereich.</p>'
                f'<div class="images">{"".join(images)}</div></article>')
    changed = "".join(card(value) for value in manifest["comparisons"] if value["status"] != "matched")
    matched = [value for value in manifest["comparisons"] if value["status"] == "matched"]
    run = manifest.get("run") or {}
    source = run.get("source", {})
    problems = "".join(f"<li>{escape(problem)}</li>" for problem in manifest["problems"])
    summary = manifest["junit"]
    return ("<!doctype html><html lang=\"de\"><meta charset=\"utf-8\">"
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
            "<title>Golden Review</title><style>body{font:16px system-ui;margin:2rem;color:#20242a}"
            "h1,h2{overflow-wrap:anywhere}article{border-top:1px solid #bbb;padding:1rem 0}"
            ".images{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:1rem}"
            "figure{margin:0;min-width:0}figcaption{font-weight:bold;margin-bottom:.5rem}"
            "img{max-width:100%;height:auto}details{margin-top:2rem}code{overflow-wrap:anywhere}"
            "@media(max-width:700px){.images{grid-template-columns:1fr}body{margin:1rem}}</style>"
            f'<h1>Golden Review: {escape(manifest["result"])}</h1>'
            f'<p>Lauf: {escape(str(run.get("run_id", "nicht verfügbar")))} · '
            f'{escape(str(run.get("started_at", "")))}</p>'
            f'<p>Quellrevision: <code>{escape(str(source.get("revision", "nicht verfügbar")))}</code> · '
            f'Arbeitskopie geändert: {escape(str(source.get("dirty", "unbekannt")))}</p>'
            f'<p>Aktueller Lauf: {manifest["current_run"]}; JUnit: {summary["tests"]} Tests, '
            f'{summary["failures"]} Fehler, {summary["errors"]} Ausnahmen, {summary["skipped"]} übersprungen.</p>'
            '<p>Dieser Bericht erteilt keine Freigabe. Ausschließlich einzeln geprüfte, schreibbare '
            'Referenzen können mit dem lokalen apply-Befehl übernommen werden. Anschließend frisch prüfen.</p>'
            f'<ul>{problems}</ul>{changed or "<p>Keine abweichenden Bilddatensätze vorhanden. Der Laufstatus bleibt maßgeblich.</p>"}'
            f'<details><summary>{len(matched)} unveränderte Vergleiche</summary>'
            + "".join(card(value) for value in matched) + "</details></html>\n")


def in_ci() -> bool:
    return any(os.environ.get(key, "").lower() not in {"", "false"}
               for key in ("CI", "GITHUB_ACTIONS"))


def png_dimensions(data: bytes) -> tuple[int, int]:
    if len(data) < 33 or data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR":
        raise ReviewError("Candidate is not a PNG image")
    if struct.unpack(">I", data[8:12])[0] != 13:
        raise ReviewError("Candidate has an invalid PNG header")
    return struct.unpack(">II", data[16:24])


def apply(repo: Path, reports: Path, accepted: list[str]) -> list[str]:
    if in_ci():
        raise ReviewError("CI may not update golden baselines")
    if not accepted or len(accepted) != len(set(accepted)):
        raise ReviewError("Name each accepted golden exactly once with --accept")
    manifest = read_json(safe_path(reports, "review/manifest.json"))
    run = read_run(reports)
    if (manifest.get("schema_version") != SCHEMA_VERSION or manifest.get("run") != run
            or manifest.get("current_run") is not True
            or manifest.get("result") not in {"passed", "failed"}
            or manifest.get("problems") != []):
        raise ReviewError("Only a valid current completed review can update references")
    if source_snapshot(repo)["fingerprint"] != run["source"]["fingerprint"]:
        raise ReviewError("Source inputs changed; generate a fresh review first")
    registry = risks(repo)
    entries = {}
    comparisons = manifest.get("comparisons")
    if not isinstance(comparisons, list):
        raise ReviewError("Invalid comparison manifest")
    for value in comparisons:
        if not isinstance(value, dict):
            raise ReviewError("Invalid comparison manifest entry")
        identity = canonical(value.get("id"), png=True)
        if identity in entries:
            raise ReviewError(f"Duplicate comparison identity: {identity}")
        entries[identity] = value
    pending = []
    # Validate the entire selection before creating directories or replacing any file.
    for identity in accepted:
        canonical(identity, png=True)
        value = entries.get(identity)
        if value is None or identity not in registry:
            raise ReviewError(f"Unknown or unregistered golden: {identity}")
        if identity.startswith(READ_ONLY) or value.get("update_allowed") is not True:
            raise ReviewError(f"Reference is read-only: {identity}")
        if value.get("status") not in {"mismatch", "missing"}:
            raise ReviewError(f"Reference is not an explicit changed or new candidate: {identity}")
        metadata = value.get("record")
        if not isinstance(metadata, dict) or set(metadata) != {"path", "sha256"}:
            raise ReviewError("Missing comparison record identity")
        path = safe_path(reports, metadata["path"])
        if digest(path.read_bytes()) != metadata["sha256"]:
            raise ReviewError(f"Comparison metadata changed: {identity}")
        original = record(reports, path, run)
        if {key: item for key, item in value.items() if key not in {"record", "risk"}} != original:
            raise ReviewError(f"Manifest differs from the compared image: {identity}")
        target = safe_path(repo, BASELINES + "/" + identity, png=True)
        if value["status"] == "missing":
            if target.exists() or value["baseline_sha256"] is not None:
                raise ReviewError(f"New reference already exists: {identity}")
        elif not target.is_file() or digest(target.read_bytes()) != value["baseline_sha256"]:
            raise ReviewError(f"Baseline changed since review: {identity}")
        actual = safe_path(reports, value["actual"]["path"], png=True).read_bytes()
        if digest(actual) != value["actual"]["sha256"]:
            raise ReviewError(f"Candidate changed during acceptance: {identity}")
        if png_dimensions(actual) != (value["actual_width"], value["actual_height"]):
            raise ReviewError(f"Candidate dimensions differ from the review: {identity}")
        pending.append((target, actual))
    for target, actual in pending:
        target.parent.mkdir(parents=True, exist_ok=True)
        temporary = target.with_name(target.name + ".review-" + uuid.uuid4().hex)
        try:
            with temporary.open("xb") as stream:
                stream.write(actual)
                stream.flush()
                os.fsync(stream.fileno())
            temporary.replace(target)
        finally:
            temporary.unlink(missing_ok=True)
    return accepted


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("begin", "report", "apply"):
        command = commands.add_parser(name)
        command.add_argument("--repo-root", type=Path, default=Path(__file__).resolve().parents[2])
        paths = command.add_mutually_exclusive_group() if name == "apply" else command
        paths.add_argument("--reports", type=Path)
        if name == "report":
            command.add_argument("--junit", type=Path, action="append", default=[])
            command.add_argument("--run-id")
            command.add_argument("--test-outcome", required=True,
                                 choices=("passed", "failed", "skipped", "incomplete"))
        elif name == "apply":
            paths.add_argument("--manifest", type=Path,
                               help="The exact review/manifest.json file to accept from")
            command.add_argument("--accept", action="append", required=True)
    arguments = parser.parse_args(argv)
    try:
        repo = arguments.repo_root.resolve(strict=True)
        manifest_path = getattr(arguments, "manifest", None)
        if manifest_path is not None:
            if manifest_path.name != "manifest.json" or manifest_path.parent.name != "review":
                raise ReviewError("--manifest must name a review/manifest.json file")
            reports = manifest_path.absolute().parent.parent
        else:
            reports = arguments.reports or repo / REPORTS
        reports = reports.absolute()
        if reports.is_symlink():
            raise ReviewError("Review root may not be a symlink")
        if arguments.command == "begin":
            print(json.dumps(begin(repo, reports), sort_keys=True))
        elif arguments.command == "report":
            result = report(repo, reports, arguments.junit, arguments.test_outcome, arguments.run_id)
            print(f"Golden review: {result['result']}; {len(result['comparisons'])} comparisons; "
                  f"{reports / 'review/index.html'}")
            # A report must not conceal a failed comparison if the surrounding test task
            # accidentally swallowed it. A genuinely failed Test already carries its error.
            return int(bool(result["problems"]) or (
                arguments.test_outcome == "passed" and result["result"] in {"failed", "incomplete"}))
        else:
            result = apply(repo, reports, arguments.accept)
            print("Accepted: " + ", ".join(result) + ". Run the golden tests again before committing.")
    except (ReviewError, OSError, UnicodeError, KeyError, TypeError) as error:
        print(f"Golden review refused: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
