#!/usr/bin/env python3
"""One versioned, conservative verification policy for local, PR, main and release gates."""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import json
import re
import subprocess
import sys
from typing import Iterable

POLICY_VERSION = "5"
PROFILES = frozenset({"docs", "host", "full"})
TARGET_API = "37.0"
SOAK_JOB = "gesture-soak / soak"
SOAK_INPUTS = frozenset({
    "app/src/androidTest/java/de/thonktank/autosecretary/ui/today/TouchGestureDriver.java",
    "scripts/ci/run-instrumentation-soak.sh",
    ".github/workflows/instrumentation-soak.yml",
})
RELEASE_UPGRADE_INPUTS = frozenset({
    "app/src/androidTest/java/de/thonktank/autosecretary/UpgradePersistenceProbe.java",
    "app/src/androidTest/java/de/thonktank/autosecretary/UpgradeProbeInstrumentation.java",
    "app/src/androidTest/java/de/thonktank/autosecretary/SignedAssistantProbe.java",
    "app/src/androidTest/java/de/thonktank/autosecretary/EarlyDiagnosticInstrumentation.java",
    "app/src/androidTest/java/de/thonktank/autosecretary/DiagnosticProbeInstrumentation.java",
    "app/src/androidTest/AndroidManifest.xml",
    "app/src/androidTest/AndroidManifest-upgrade.xml",
})
@dataclass(frozen=True)
class Change:
    status: str
    path: str
    old_path: str | None = None


@dataclass(frozen=True)
class ChangeScope:
    profile: str
    release_required: bool
    reasons: tuple[str, ...] = ()
    soak_required: bool = False

    def __post_init__(self):
        if self.profile not in PROFILES:
            raise ValueError(f"Unknown verification profile: {self.profile}")
        if self.release_required and self.profile in {"docs", "host"}:
            raise ValueError("Non-product profiles cannot publish")
        if type(self.soak_required) is not bool or (self.soak_required and self.profile != "full"):
            raise ValueError("Soak requires the full profile")

    @property
    def quality_required(self) -> bool:
        return self.profile != "docs"

    @property
    def instrumentation_required(self) -> bool:
        return self.profile == "full"

    @property
    def native_api(self) -> str:
        return TARGET_API

    def github_output(self) -> str:
        values = {
            "verification_profile": self.profile,
            "verification_policy": POLICY_VERSION,
            "verification_reasons": json.dumps(self.reasons, ensure_ascii=True),
            "quality_required": str(self.quality_required).lower(),
            "instrumentation_required": str(self.instrumentation_required).lower(),
            "soak_required": str(self.soak_required).lower(),
            "release_required": str(self.release_required).lower(),
            "native_api": self.native_api,
        }
        return "\n".join(f"{key}={value}" for key, value in values.items())


def policy_job(profile: str, version: str = POLICY_VERSION, *, soak_required: bool = False) -> str:
    if profile not in PROFILES or version != POLICY_VERSION:
        raise ValueError("Unsupported verification policy/profile")
    ChangeScope(profile, False, soak_required=soak_required)
    return f"verification-policy ({version}, {profile}, soak={str(soak_required).lower()})"


def required_jobs(profile: str, *, soak_required: bool = False) -> frozenset[str]:
    scope = ChangeScope(profile, profile == "full", soak_required=soak_required)
    result = {"release_scope", policy_job(profile, soak_required=soak_required), "instrumentation-gate", "pull-request-gate"}
    if scope.quality_required:
        result.update({"quality", "quality-host"})
    if scope.instrumentation_required:
        result.add("quality-android")
    if scope.soak_required:
        result.add(SOAK_JOB)
    return frozenset(result)


def _is_documentation(path: str) -> bool:
    return path.startswith("docs/") or ("/" not in path and path.endswith(".md"))


def _is_host_test(path: str) -> bool:
    if path == "scripts/benchmark/test_compare_task_card.py":
        return True
    return path.startswith(("app/src/test/", "core-domain/src/test/", "today-core/src/test/",
                            "core-domain/src/testFixtures/", "today-core/src/testFixtures/")) or (
        path.startswith(("scripts/ci/", "scripts/release/"))
        and path.rsplit("/", 1)[-1].startswith("test_") and path.endswith(".py"))


def _requires_release(path: str) -> bool:
    if path in RELEASE_UPGRADE_INPUTS:
        return True
    if _is_documentation(path) or _is_host_test(path):
        return False
    if path.startswith(("app/src/androidTest/", "app/src/debug/", "app/schemas/")):
        return False
    if path == "app/proguard-debug.pro":
        return False
    # An unknown input can affect packaging. Never silently suppress its release gates.
    return True


def _valid_path(path: str) -> bool:
    return (bool(path) and path == path.strip() and "\\" not in path
            and "\n" not in path and "\r" not in path and not path.startswith("/")
            and ".." not in path.split("/"))


def classify_changes(changes: Iterable[Change]) -> ChangeScope:
    values = tuple(changes)
    if any(not _valid_path(c.path) or (c.old_path is not None and not _valid_path(c.old_path))
           or re.fullmatch(r"[AMDTU]|[RC](?:100|[0-9]{1,2})", c.status) is None
           or (c.status.startswith(("R", "C")) != (c.old_path is not None)) for c in values):
        return ChangeScope("full", True, ("invalid_or_unknown_diff_entry",), soak_required=True)
    relevant = tuple(c for c in values if not (_is_documentation(c.path)
                     and (c.old_path is None or _is_documentation(c.old_path))))
    if not relevant:
        return ChangeScope("docs", False, ("documentation_or_empty_diff",))
    release = any(_requires_release(p) for c in relevant for p in (c.path, c.old_path) if p)
    if all(c.status[0] in "AMDRC" and _is_host_test(c.path)
           and (c.old_path is None or _is_host_test(c.old_path)) for c in relevant):
        return ChangeScope("host", False, ("host_tests_only",))
    soak = any(p in SOAK_INPUTS for c in relevant for p in (c.path, c.old_path))
    structural = tuple(c for c in relevant if c.status not in {"M", "A"})
    if structural:
        return ChangeScope("full", release, tuple(f"structural_change:{c.status}:{c.path}" for c in structural), soak_required=soak)
    return ChangeScope("full", release, tuple(f"full_scope:{c.status}:{c.path}" for c in relevant), soak_required=soak)


def classify(paths: Iterable[str]) -> ChangeScope:
    """Legacy path-list adapter. CI/local entrypoints use the status-aware Git reader below."""
    return classify_changes(Change("M", path.rstrip("\n")) for path in paths if path.rstrip("\n"))


def parse_name_status(raw: str) -> tuple[Change, ...]:
    fields = raw.split("\0")
    if fields[-1] != "":
        raise ValueError("Git name-status output is not NUL terminated")
    fields.pop()
    result = []
    while fields:
        status = fields.pop(0)
        if not fields:
            raise ValueError("Missing diff path")
        path = fields.pop(0)
        if status.startswith(("R", "C")):
            if not fields:
                raise ValueError("Missing rename destination")
            result.append(Change(status, fields.pop(0), path))
        else:
            result.append(Change(status, path))
    return tuple(result)


def git_scope(base: str, head: str = "HEAD", *, working_tree: bool = False,
              cwd: str | None = None) -> ChangeScope:
    try:
        def git(*arguments: str) -> str:
            return subprocess.check_output(["git", *arguments], text=True, stderr=subprocess.PIPE, cwd=cwd)

        def commit(ref: str) -> str:
            value = git("rev-parse", "--verify", "--end-of-options", ref + "^{commit}").strip()
            if re.fullmatch(r"[0-9a-f]{40,64}", value) is None:
                raise ValueError("Invalid resolved commit")
            return value

        arguments = ["diff", "--name-status", "-z", "--find-renames", commit(base)]
        if not working_tree:
            arguments.append(commit(head))
        arguments.append("--")
        changes = list(parse_name_status(git(*arguments)))
        if working_tree:
            changes.extend(Change("A", path) for path in
                           git("ls-files", "--others", "--exclude-standard", "-z").split("\0") if path)
        return classify_changes(changes)
    except (OSError, subprocess.SubprocessError, ValueError, UnicodeError):
        return ChangeScope("full", True, ("diff_evidence_unavailable",), soak_required=True)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--all", action="store_true", help="Explicit full verification")
    parser.add_argument("--base", help="Git base used for status-aware classification")
    parser.add_argument("--head")
    parser.add_argument("--working-tree", action="store_true", help="Include local edits and untracked files")
    parser.add_argument("--profile-only", action="store_true")
    args = parser.parse_args(argv)
    if args.all:
        scope = ChangeScope("full", True, ("explicit_full_verification",), soak_required=True)
    elif args.base is None and args.head is None and not args.working_tree:
        scope = classify(sys.stdin)
    elif not args.base or args.head == "":
        reason = "missing_diff_base" if not args.base else "missing_diff_head"
        scope = ChangeScope("full", True, (reason,), soak_required=True)
    else:
        scope = git_scope(args.base, args.head or "HEAD", working_tree=args.working_tree)
    print(scope.profile if args.profile_only else scope.github_output())
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
