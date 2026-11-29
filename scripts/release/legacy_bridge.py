"""Keep the small updater visible in the 30 releases read by legacy clients."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile

from release_tool import build_metadata, file_sha256, version_from_tag, write_json

# The signed, pre-model product. Every renewal builds this same source with a newer version code.
BRIDGE_SOURCE = "46ca317014a898323f406cee5443429117d7ca91"
PREFIX = "forest-android-"
FIRST_BRIDGE = 1022201


def refresh_needed(releases):
    return not any(not release.get("draft") and not release.get("prerelease")
                   and (version_from_tag(release.get("tag_name"), PREFIX) or 0) >= FIRST_BRIDGE
                   for release in releases[:27])


def command(*args, cwd=None):
    return subprocess.check_output(args, text=True, cwd=cwd).strip()


def prepare(plan, releases, output):
    if not refresh_needed(releases):
        return
    # Reserve the last retry slot of the preceding product window. The new offline
    # build remains strictly newer, even for someone who takes both updates together.
    code = (plan["versionCode"] // 100) * 100 - 1
    tag = f"{PREFIX}{code}"
    bridge = dict(plan, tag=tag, versionCode=code,
                  versionName=f'{plan["versionName"]}-zwischenversion')
    with tempfile.TemporaryDirectory() as directory:
        source = Path(directory) / "source"
        command("git", "fetch", "--depth=1", "origin", BRIDGE_SOURCE)
        command("git", "worktree", "add", "--detach", str(source), BRIDGE_SOURCE)
        try:
            subprocess.run(["./gradlew", "assembleRelease", "-PrequireReleaseSigning=true",
                            f"-PversionCode={code}", f'-PversionName={bridge["versionName"]}'],
                           cwd=source, check=True)
            apk = source / "app/build/outputs/apk/release/app-release.apk"
            if apk.stat().st_size >= 8 * 1024 * 1024:
                raise ValueError("Bridge exceeds the legacy release limit")
            tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / plan["androidBuildTools"]
            evidence = command(str(tools / "apksigner"), "verify", "--print-certs", str(apk))
            if "Signer #1 certificate SHA-256 digest: " + plan["signerSha256"] not in evidence.splitlines():
                raise ValueError("Unexpected bridge signer")
            identity = command(str(tools / "aapt"), "dump", "badging", str(apk)).splitlines()[0]
            if f'package: name=\'{plan["packageName"]}\' versionCode=\'{code}\'' not in identity:
                raise ValueError("Unexpected bridge package or version")
            output.mkdir()
            (output / plan["apkAsset"]).write_bytes(apk.read_bytes())
            write_json(output / plan["metadataAsset"], build_metadata(bridge, apk))
            write_json(output / "plan.json", bridge)
        finally:
            command("git", "worktree", "remove", "--force", str(source))


def publish(directory):
    if not directory.is_dir():
        return
    plan = json.loads((directory / "plan.json").read_text())
    tag = plan["tag"]
    repo = plan["repository"]
    releases = json.loads(command("gh", "api", "--paginate", "--slurp", f"repos/{repo}/releases?per_page=100"))
    entry = next((r for page in releases for r in page if r["tag_name"] == tag), None)
    if entry and entry["target_commitish"] != plan["commitSha"]:
        raise ValueError("Bridge tag points to another source")
    if not entry:
        command("gh", "release", "create", tag, "--draft", "--target", plan["commitSha"],
                "--title", "AutoSecretary · Zwischenversion", "--notes", "Bereitet das Update auf den lokalen Assistenten vor.")
    files = [directory / plan[key] for key in ("apkAsset", "metadataAsset")]
    if not entry or entry["draft"]:
        command("gh", "release", "upload", tag, *(str(f) for f in files), "--clobber")
    with tempfile.TemporaryDirectory() as proof:
        command("gh", "release", "download", tag, "--dir", proof)
        for file in files:
            if file_sha256(Path(proof) / file.name) != file_sha256(file):
                raise ValueError("Published bridge differs from verified package")
    if not entry or entry["draft"]:
        command("gh", "release", "edit", tag, "--draft=false", "--latest=false")
    # Read exactly the feed the old updater sees before the large product is published.
    first_page = json.loads(command("gh", "api", f"repos/{repo}/releases?per_page=30"))
    if refresh_needed(first_page):
        raise ValueError("Bridge is not visible to legacy clients")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["prepare", "publish"])
    parser.add_argument("directory", type=Path)
    parser.add_argument("--plan", type=Path)
    parser.add_argument("--releases", type=Path)
    args = parser.parse_args()
    if args.mode == "prepare":
        prepare(json.loads(args.plan.read_text()), json.loads(args.releases.read_text()), args.directory)
    else:
        publish(args.directory)
