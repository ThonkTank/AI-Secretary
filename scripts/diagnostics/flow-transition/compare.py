#!/usr/bin/env python3
"""Compare graph transitions against a Git revision, without Android or Gradle.

Run with JDK 21 on PATH: python3 scripts/diagnostics/flow-transition/compare.py BASE
Only temporary Java classes/sources are created; no model, APK or shared cache is used.
"""
import pathlib
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[3]
PROBE = pathlib.Path(__file__).with_name("FlowTransitionProbe.java")
SOURCE = "core-domain/src/main/java/"


def run(label, revision, directory):
    target = directory / label
    target.mkdir()
    files = (subprocess.check_output(
        ["git", "ls-tree", "-r", "--name-only", revision, "--", SOURCE], cwd=ROOT, text=True
    ).splitlines() if revision else sorted(str(path.relative_to(ROOT)) for path in (ROOT / SOURCE).rglob("*.java")))
    sources = []
    for name in files:
        if not name.endswith(".java"):
            continue
        content = (subprocess.check_output(["git", "show", f"{revision}:{name}"], cwd=ROOT, text=True)
                   if revision else (ROOT / name).read_text())
        path = target / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        sources.append(str(path))
    classes = target / "classes"
    subprocess.run(["javac", "--release", "17", "-d", str(classes), *sources, str(PROBE)], check=True)
    result = subprocess.run(["java", "-Xms128m", "-Xmx512m", "-Xbatch", "-XX:-TieredCompilation",
                             "-XX:CompileThreshold=100", "-cp", str(classes),
                             "FlowTransitionProbe"], text=True, capture_output=True, check=True)
    print(label + "\n" + result.stderr, end="")
    return result.stdout


if __name__ == "__main__":
    base = subprocess.check_output(["git", "rev-parse", "--verify", sys.argv[1] + "^{commit}"],
                                   cwd=ROOT, text=True).strip()
    print("before=" + base + " after=working-tree", flush=True)
    with tempfile.TemporaryDirectory(prefix="flow-transition-", dir=ROOT.parent) as temp:
        before = run("before", base, pathlib.Path(temp))
        after = run("after", None, pathlib.Path(temp))
        if before != after:
            raise SystemExit("FAIL: transition traces differ")
        print(f"PASS: {len(before.splitlines())} identical transition observations")
