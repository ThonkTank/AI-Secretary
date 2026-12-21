#!/usr/bin/env python3
"""Compile real domain/editor sources twice; compare traces and host allocation/time.

Usage: JAVA_HOME=/path/to/jdk21 python3 scripts/diagnostics/editor-snapshot/compare.py BASE
Uses already cached Kotlin compiler jars. No Gradle, downloads, Android models or APKs.
"""
import os
import pathlib
import subprocess
import sys
import tempfile

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[2]
CACHE = pathlib.Path(os.environ.get("GRADLE_USER_HOME", pathlib.Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
JAVA = str(pathlib.Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else "java"
JAVAC = str(pathlib.Path(os.environ["JAVA_HOME"]) / "bin/javac") if "JAVA_HOME" in os.environ else "javac"
APP = "app/src/main/java/de/thonktank/autosecretary/"
NAMES = [APP + n + ".java" for n in ["TaskDraftSnapshot", "EditorStepState", "EditorStepSavedStateCodec", "BundleValues", "StepCadenceMode"]]
KOTLIN = "app/src/main/kotlin/de/thonktank/autosecretary/TaskEditorDraft.kt"


def jar(group, artifact, version=None):
    paths = sorted((CACHE / group / artifact).glob((version or "*") + "/*/*.jar"))
    if not paths:
        raise SystemExit(f"Missing cached {group}:{artifact}; populate normal project dependencies first")
    return str(paths[-1])


stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.3.21")
compiler = os.pathsep.join([jar("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.3.21"), stdlib,
    jar("org.jetbrains.kotlin", "kotlin-script-runtime", "2.3.21"),
    jar("org.jetbrains.kotlin", "kotlin-reflect"), jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm"),
    jar("org.jetbrains", "annotations")])


def run(label, revision, temp):
    target = temp / label
    target.mkdir()
    names = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", revision or "HEAD", "--", "core-domain/src/main/java"], cwd=ROOT, text=True).splitlines()
    names = [name for name in names if name.endswith(".java")] + NAMES + [KOTLIN]
    for name in names:
        content = subprocess.check_output(["git", "show", f"{revision}:{name}"], cwd=ROOT) if revision else (ROOT / name).read_bytes()
        dest = target / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(content)
    classes = target / "classes"
    classes.mkdir()
    domain = [str(target / n) for n in names if n.startswith("core-domain")]
    subprocess.run([JAVAC, "--release", "17", "-d", str(classes), *domain, str(HERE / "Bundle.java")], check=True)
    cp = os.pathsep.join([str(classes), stdlib])
    app = [str(target / n) for n in NAMES]
    subprocess.run([JAVA, "-Xmx512m", "-cp", compiler, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
        "-jvm-target", "17", "-classpath", cp, "-d", str(classes), str(target / KOTLIN), str(HERE / "EditorSnapshotProbe.kt"), *app], check=True)
    subprocess.run([JAVAC, "--release", "17", "-cp", cp, "-d", str(classes), *app], check=True)
    trace = None
    for fork in range(1, 4):
        result = subprocess.run([JAVA, "-Xms128m", "-Xmx512m", "-Xbatch", "-XX:-TieredCompilation", "-XX:CompileThreshold=100",
            "-cp", cp, "de.thonktank.autosecretary.EditorSnapshotProbeKt"], text=True, capture_output=True, check=True)
        print(f"{label} fork={fork}\n" + result.stderr, end="", flush=True)
        if trace is not None and trace != result.stdout:
            raise SystemExit("FAIL: semantic traces differ across JVM forks")
        trace = result.stdout
    return trace


if __name__ == "__main__":
    base = subprocess.check_output(["git", "rev-parse", "--verify", sys.argv[1] + "^{commit}"], cwd=ROOT, text=True).strip()
    print("before=" + base + " after=working-tree", flush=True)
    with tempfile.TemporaryDirectory(prefix="editor-snapshot-", dir=ROOT.parent) as temp:
        before = run("before", base, pathlib.Path(temp))
        after = run("after", None, pathlib.Path(temp))
        if before != after:
            raise SystemExit("FAIL: semantic traces differ")
        print(f"PASS: {len(before.splitlines())} identical snapshot/Bundle/definition observations")
