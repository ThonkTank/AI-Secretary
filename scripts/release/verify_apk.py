#!/usr/bin/env python3
"""Verify an actual APK with Android SDK tools against independently supplied identity."""
from __future__ import annotations

import argparse
from pathlib import Path
import re
import subprocess
import sys


class ApkVerificationError(ValueError):
    pass


def verify_apk(apk: Path, build_tools: Path, signer: str, *,
               package_name: str | None = None, version_code: str | None = None,
               version_name: str | None = None, older_than: str | None = None) -> None:
    if (version_code is None) != (version_name is None):
        raise ApkVerificationError("Version code and name must be supplied together")
    if version_code is not None and package_name is None:
        raise ApkVerificationError("Version verification requires a package name")
    if older_than is not None and version_code is None:
        raise ApkVerificationError("Upgrade ordering requires an expected source version")

    def run(tool: str, *arguments: str) -> str:
        result = subprocess.run([str(build_tools / tool), *arguments],
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        # Preserve SDK output bytes, including CR characters, for comparisons.
        output = result.stdout.decode("utf-8")
        error = result.stderr.decode("utf-8")
        if error:
            print(error, file=sys.stderr, end="")
        if result.returncode:
            if output:
                print(output, file=sys.stderr, end="")
            raise ApkVerificationError(f"{tool} failed ({result.returncode}) for {apk}")
        return output

    print(run("apksigner", "verify", "--verbose", str(apk)), end="")
    certificates = run("apksigner", "verify", "--print-certs", str(apk))
    prefix = "Signer #1 certificate SHA-256 digest: "
    # Match the existing SDK contract: only Signer #1, lowercase normalization,
    # and no acceptance of multiple matching digest lines as a single identity.
    actual_signer = "\n".join(line[len(prefix):] for line in certificates.split("\n")
                              if line.startswith(prefix)).rstrip("\n").lower()
    if actual_signer != signer:
        raise ApkVerificationError(f"Unexpected signer for {apk}")
    if package_name is None:
        return

    badging = run("aapt", "dump", "badging", str(apk)).split("\n", 1)[0]
    markers = [f"package: name='{package_name}'"]
    if version_code is not None:
        markers.extend((f"versionCode='{version_code}'", f"versionName='{version_name}'"))
    # These ordered, literal fields preserve the workflow's shell case contract;
    # unrelated SDK fields may occur between them or after them.
    position = 0
    for marker in markers:
        found = badging.find(marker, position)
        if found < 0:
            raise ApkVerificationError(f"Unexpected package/version for {apk}: {badging}")
        position = found + len(marker)
    if older_than is not None:
        # Preserve the source-only numeric check in addition to the field match.
        match = re.match(r".*versionCode='([0-9]*)'.*", badging)
        actual_version = match[1] if match else ""
        if actual_version != version_code or not actual_version:
            raise ApkVerificationError(f"Unexpected source version for {apk}")
        if int(actual_version) >= int(older_than):
            raise ApkVerificationError("Source version must be older than the candidate")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--build-tools", type=Path, required=True)
    parser.add_argument("--signer", required=True)
    parser.add_argument("--package-name")
    parser.add_argument("--version-code")
    parser.add_argument("--version-name")
    parser.add_argument("--older-than")
    args = parser.parse_args(argv)
    try:
        verify_apk(**vars(args))
    except (OSError, ValueError) as error:
        parser.exit(1, f"APK verification failed: {error}\n")
    print(f"APK identity verified: {args.apk}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
