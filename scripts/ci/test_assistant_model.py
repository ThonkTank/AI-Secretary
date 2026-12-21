"""Exercise model upgrades through the real descriptor, staging and APK verifier."""
import hashlib
import importlib.util
import io
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
import warnings
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/assistant"))
from model_contract import load
from prepare_model import stage

spec = importlib.util.spec_from_file_location("check_assistant_apk", ROOT / "scripts/ci/check-assistant-apk.py")
apk_check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(apk_check)


class AssistantModelTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.cache = self.root / "shared-cache"
        self.assets = self.root / "generated/assistant"
        self.descriptor = self.root / "model.properties"

    def contract(self, content=b"weights-one", name="test.gguf"):
        self.descriptor.write_text(
            f"filename={name}\nsizeBytes={len(content)}\n"
            f"sha256={hashlib.sha256(content).hexdigest()}\n"
            "sourceRepository=example/model\nsourceRevision=" + "a" * 40 + "\n")
        return load(self.descriptor)

    def package(self, entries, compression=ZIP_STORED, abis=None):
        apk = self.root / "test.apk"
        with warnings.catch_warnings(), ZipFile(apk, "w", compression=compression) as package:
            warnings.simplefilter("ignore", UserWarning)
            for name, content in entries:
                package.writestr("assets/assistant/" + name, content)
            for abi in (abis if abis is not None else ("armeabi-v7a", "arm64-v8a", "x86", "x86_64")):
                package.writestr(f"lib/{abi}/libautosecretary_assistant.so", b"runtime")
        return apk

    def test_descriptor_drives_download_stage_and_apk_across_equal_size_replacement(self):
        for content in (b"weights-one", b"weights-two"):
            contract = self.contract(content)
            with patch("prepare_model.urlopen", return_value=io.BytesIO(content)) as download:
                stage(self.cache, self.assets, contract)
            download.assert_called_once_with(contract.url, timeout=120)
            self.assertEqual(content, (self.assets / contract.filename).read_bytes())
            apk = self.package([(p.name, p.read_bytes()) for p in self.assets.iterdir()])
            apk_check.check(apk, 1, contract)
        # A previous generation is reusable by another checkout and must not be deleted.
        self.assertEqual(2, len(list(self.cache.iterdir())))
        self.assertEqual(["test.gguf"], [p.name for p in self.assets.iterdir()])

    def test_valid_cache_works_offline_and_retires_only_old_generated_weights(self):
        content = b"weights-one"
        contract = self.contract(content)
        self.cache.mkdir()
        (self.cache / contract.sha256).write_bytes(content)
        (self.cache / "another-build").write_bytes(b"keep")
        self.assets.mkdir(parents=True)
        (self.assets / "older.gguf").write_bytes(b"old")
        (self.assets / "readme.txt").write_bytes(b"keep")
        outside = self.root / "private.gguf"
        outside.write_bytes(b"keep")
        with patch("prepare_model.urlopen", side_effect=AssertionError("offline")):
            stage(self.cache, self.assets, contract)
        self.assertEqual({"test.gguf", "readme.txt"}, {p.name for p in self.assets.iterdir()})
        self.assertEqual(b"keep", outside.read_bytes())
        self.assertEqual(b"keep", (self.cache / "another-build").read_bytes())

    def test_wrong_download_preserves_previous_assets_and_cleans_partial(self):
        contract = self.contract()
        self.assets.mkdir(parents=True)
        (self.assets / "older.gguf").write_bytes(b"old")
        for content in (b"weights-bad", b"short"):
            with self.subTest(content=content), patch("prepare_model.urlopen", return_value=io.BytesIO(content)):
                with self.assertRaisesRegex(ValueError, "checksum"):
                    stage(self.cache, self.assets, contract)
            self.assertEqual([], list(self.cache.iterdir()))
            self.assertEqual(["older.gguf"], [p.name for p in self.assets.iterdir()])

    def test_invalid_cached_weights_are_replaced_from_verified_download(self):
        content = b"weights-one"
        contract = self.contract(content)
        self.cache.mkdir()
        cached = self.cache / contract.sha256
        for invalid in (b"weights-two", b"short"):
            with self.subTest(invalid=invalid):
                cached.write_bytes(invalid)
                with patch("prepare_model.urlopen", return_value=io.BytesIO(content)):
                    stage(self.cache, self.assets, contract)
                self.assertEqual(content, cached.read_bytes())
                self.assertEqual(content, (self.assets / contract.filename).read_bytes())

    def test_failed_install_keeps_prior_generation_and_no_partial_asset(self):
        contract = self.contract()
        self.cache.mkdir()
        (self.cache / contract.sha256).write_bytes(b"weights-one")
        self.assets.mkdir(parents=True)
        (self.assets / contract.filename).write_bytes(b"previous")
        (self.assets / "older.gguf").write_bytes(b"old")
        with patch("prepare_model.os.replace", side_effect=OSError("disk failure")):
            with self.assertRaisesRegex(OSError, "disk failure"):
                stage(self.cache, self.assets, contract)
        self.assertEqual(b"previous", (self.assets / contract.filename).read_bytes())
        self.assertEqual({"test.gguf", "older.gguf"}, {p.name for p in self.assets.iterdir()})

    def test_apk_rejects_stale_duplicate_changed_or_compressed_weights_and_missing_abi(self):
        content = b"weights-one"
        contract = self.contract(content)
        for entries, compression, abis in (
            ([("older.gguf", content)], ZIP_STORED, None),
            ([("test.gguf", content), ("older.gguf", content)], ZIP_STORED, None),
            ([("test.gguf", content), ("test.gguf", content)], ZIP_STORED, None),
            ([("test.gguf", b"weights-two")], ZIP_STORED, None),
            ([("test.gguf", b"short")], ZIP_STORED, None),
            ([("test.gguf", content)], ZIP_DEFLATED, None),
            ([("test.gguf", content)], ZIP_STORED, ["arm64-v8a"]),
        ):
            with self.subTest(entries=entries, compression=compression, abis=abis):
                with self.assertRaises(ValueError):
                    apk_check.check(self.package(entries, compression, abis), 1, contract)

    def test_descriptor_rejects_ambiguous_or_unsafe_identity(self):
        self.contract()
        valid = self.descriptor.read_text()
        for invalid in (valid + "filename=other.gguf\n", valid + "extra=true\n",
                        valid.replace("test.gguf", "../test.gguf"),
                        valid.replace("sizeBytes=11", "sizeBytes=0"),
                        valid.replace("sha256=", "sha256=invalid"),
                        valid.replace("sourceRevision=", "sourceRevision=main")):
            with self.subTest(invalid=invalid):
                self.descriptor.write_text(invalid)
                with self.assertRaises(ValueError):
                    load(self.descriptor)
        # The checked-in descriptor must be accepted by the same reader as test fixtures.
        load()


if __name__ == "__main__":
    unittest.main()
