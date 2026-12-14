#!/usr/bin/env python3
"""Require fresh JUnit evidence for the native tests selected by the CI policy."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET


def result_files(directory: Path) -> list[Path]:
    if directory.is_symlink():
        raise ValueError("The result directory must not be a symbolic link")
    files = sorted(directory.rglob("*.xml"))
    for path in files:
        if path.is_symlink() or any(parent.is_symlink() for parent in path.parents):
            raise ValueError(f"Symbolic link in test results: {path}")
    return files


def prepare(directory: Path) -> None:
    # Only generated JUnit output is removed. Device logs and other diagnostics stay intact.
    # The runner separately forces execution of its selected Gradle test task.
    for path in result_files(directory):
        path.unlink()


def selectors(selection: str) -> tuple[str, ...]:
    if not selection:
        return ()
    values = tuple(selection.split(","))
    pattern = r"(?:[A-Za-z_$][\w$]*\.)+[A-Za-z_$][\w$]*(?:#[^\s,#]+)?"
    if any(re.fullmatch(pattern, value) is None for value in values) or len(set(values)) != len(values):
        raise ValueError("Invalid or duplicate instrumentation selector")
    return values


# The two install phases belong to the independently signed upgrade gate.
SIGNED_UPGRADE_EXCLUSIONS = {
    "de.thonktank.autosecretary.UpgradePersistenceTest": {
        "seedPreviousVersion", "currentVersionStartsAndReadsPreviousData",
    },
}
TEST_ANNOTATION = re.compile(r"(?m)^[ \t]*@Test\b")
TEST_METHOD = re.compile(
    r"(?m)^[ \t]*@Test\b(?:\([^)]*\))?"
    r"(?:\s+@[\w.]+(?:\([^)]*\))?)*\s+"
    r"(?:(?:public|final|open|suspend)\s+)*(?:void|fun)\s+([A-Za-z_]\w*)\s*\("
)


def inventory(root: Path) -> tuple[str, ...]:
    """Derive exact regular JUnit methods from the checked-out test sources.

    No positive execution allowlist. Recognized but unsupported declarations fail here;
    other discoverable declarations must fail the independent runner/XML comparison.
    This conservative source inventory is not a general JUnit parser.
    """
    identities = []
    for path in sorted(root.rglob("*")):
        if path.suffix not in {".java", ".kt"} or not path.is_file():
            continue
        if path.is_symlink() or any(parent.is_symlink() for parent in path.parents):
            raise ValueError(f"Symbolic link in native sources: {path}")
        source = path.read_text(encoding="utf-8")
        count = len(TEST_ANNOTATION.findall(source))
        if not count:
            continue
        methods = TEST_METHOD.findall(source)
        if len(methods) != count or len(set(methods)) != count:
            raise ValueError(f"Unsupported or duplicate native test declaration: {path}")
        package = re.search(r"(?m)^package\s+([\w.]+)\s*;?\s*$", source)
        if package is None or re.search(r"\bclass\s+" + re.escape(path.stem) + r"\b", source) is None:
            raise ValueError(f"Cannot bind native test class: {path}")
        name = f"{package.group(1)}.{path.stem}"
        excluded = SIGNED_UPGRADE_EXCLUSIONS.get(name)
        if excluded is not None:
            if set(methods) != excluded:
                raise ValueError(f"An excluded test class changed: {name}")
            continue
        identities.extend(f"{name}#{method}" for method in methods)
    if not identities or len(set(identities)) != len(identities):
        raise ValueError("Native inventory is empty or contains duplicate identities")
    return tuple(sorted(identities))


def class_inventory(root: Path, test_class: str) -> tuple[str, ...]:
    """The expected complete class, independent of the runner's class filter."""
    selection = selectors(test_class)
    if len(selection) != 1 or "#" in selection[0]:
        raise ValueError("Complete class evidence requires exactly one class selector")
    identities = tuple(name for name in inventory(root) if name.partition("#")[0] == test_class)
    if not identities:
        raise ValueError(f"No native methods in required class: {test_class}")
    return identities


def verify(directory: Path, selection: str, api_level: str, *, exact: bool = False) -> dict:
    required = selectors(selection)
    if exact and (not required or any("#" not in name for name in required)):
        raise ValueError("Exact native evidence requires a nonempty method inventory")
    files = result_files(directory)
    if not files:
        raise ValueError("No fresh JUnit results were produced")
    executed: set[tuple[str, str]] = set()
    seen: set[tuple[str, str]] = set()
    skipped = 0
    sources = []
    for path in files:
        data = path.read_bytes()
        root = ET.fromstring(data)
        if root.tag not in {"testsuite", "testsuites"}:
            raise ValueError(f"Unrecognized JUnit result: {path}")
        if any(True for _ in root.iter("failure")) or any(True for _ in root.iter("error")):
            raise ValueError(f"Failed native test in {path}")
        for suite in (element for element in root.iter() if element.tag in {"testsuite", "testsuites"}):
            cases = list(suite.iter("testcase"))
            counts = {"tests": len(cases), "failures": 0, "errors": 0,
                      "skipped": sum(case.find("skipped") is not None for case in cases)}
            for key, actual in counts.items():
                declared = suite.get(key)
                if declared is None:
                    continue
                if not declared.isdecimal():
                    raise ValueError(f"Invalid JUnit {key} in {path}")
                # AGP 9.2's ddmlib 32.2 counts only IGNORED in the outer summary,
                # but IGNORED + ASSUMPTION_FAILURE in each testsuite and its nodes.
                # Execution evidence always comes from testcase nodes, never this header.
                aggregate_skips = suite.tag == "testsuites" and key == "skipped"
                if (int(declared) > actual if aggregate_skips else int(declared) != actual):
                    raise ValueError(f"Incomplete or inconsistent JUnit {key} in {path}")
        for case in root.iter("testcase"):
            identity = (case.get("classname", ""), case.get("name", ""))
            if not all(value and value == value.strip() for value in identity):
                raise ValueError(f"Missing native test identity in {path}")
            if identity in seen:
                raise ValueError(f"Duplicate native test result: {identity}")
            seen.add(identity)
            if case.find("skipped") is not None:
                skipped += 1
            else:
                executed.add(identity)
        sources.append({"path": path.relative_to(directory).as_posix(),
                        "sha256": hashlib.sha256(data).hexdigest()})
    if not executed:
        raise ValueError("No native tests were executed")
    for selector in required:
        name, separator, method = selector.partition("#")
        if not any(test_class == name and (not separator or test_method == method)
                   for test_class, test_method in executed):
            raise ValueError(f"Required native test was not executed: {selector}")
    if exact:
        actual = {f"{name}#{method}" for name, method in executed}
        if skipped or actual != set(required):
            missing = sorted(set(required) - actual)
            extra = sorted(actual - set(required))
            raise ValueError(f"Exact native evidence mismatch: skipped={skipped}, missing={missing}, extra={extra}")
    return {"status": "passed", "api_level": api_level, "required": list(required),
            "executed": len(executed), "skipped": skipped,
            "tests": [f"{name}#{method}" for name, method in sorted(executed)], "sources": sources}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("prepare", "verify", "inventory"))
    parser.add_argument("--results", type=Path)
    parser.add_argument("--source-root", type=Path)
    parser.add_argument("--test-class")
    parser.add_argument("--exact", action="store_true")
    parser.add_argument("--selection", default="")
    parser.add_argument("--api-level", default="unknown")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args(argv)
    try:
        if args.command == "inventory":
            if args.source_root is None:
                raise ValueError("Native inventory requires a source root")
            identities = (inventory(args.source_root) if args.test_class is None
                          else class_inventory(args.source_root, args.test_class))
            print(",".join(identities))
            return 0
        if args.results is None:
            raise ValueError("Native evidence requires a results directory")
        if args.command == "prepare":
            prepare(args.results)
            return 0
        report = verify(args.results, args.selection, args.api_level, exact=args.exact)
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(f"Native evidence verified on API {args.api_level}: "
              f"{report['executed']} executed, {report['skipped']} skipped, "
              f"{len(report['required'])} required selectors")
        return 0
    except (OSError, ValueError, ET.ParseError) as error:
        parser.exit(1, f"Native evidence rejected: {error}\n")


if __name__ == "__main__":
    raise SystemExit(main())
