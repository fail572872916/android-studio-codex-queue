import io
import json
import os
from pathlib import Path
import stat
import tarfile
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import prepare_sdk as sdk


class PrepareSdkTest(unittest.TestCase):
    def test_manifest_locks_the_supported_build_and_all_matrix_platforms(self):
        manifest = json.loads(sdk.MANIFEST.read_text(encoding="utf-8"))
        self.assertEqual(sdk.EXPECTED_BUILD, manifest["build"])
        self.assertEqual({"linux-x86_64", "windows-x86_64", "darwin-arm64", "darwin-x86_64"}, set(manifest["archives"]))
        for spec in manifest["archives"].values():
            self.assertRegex(spec["sha256"], r"^[0-9a-f]{64}$")
            self.assertTrue(spec["url"].startswith("https://edgedl.me.gvt1.com/android/studio/"))

    def test_checksum_failure_prevents_extraction_and_installation(self):
        with tempfile.TemporaryDirectory() as temporary:
            destination = Path(temporary) / "SDK with spaces"

            def download(args, **kwargs):
                Path(args[args.index("--output") + 1]).write_bytes(b"corrupt download")

            with patch.object(sdk, "platform_key", return_value="linux-x86_64"), patch.object(sdk.subprocess, "run", side_effect=download), patch.object(sdk, "extract_archive") as extract:
                with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                    sdk.prepare(destination)
                extract.assert_not_called()
            self.assertFalse(destination.exists())

    def test_zip_extracts_only_build_dependencies_and_preserves_unicode(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            archive = root / "studio.zip"
            with zipfile.ZipFile(archive, "w") as package:
                package.writestr("android-studio/lib/platform.jar", b"platform")
                package.writestr("android-studio/jbr/lib/中文路径.txt", b"runtime")
                package.writestr("android-studio/plugins/gemini/lib/aiplugin.jar", b"agent")
                package.writestr("android-studio/plugins/unrelated/lib/unused.jar", b"skip")
                package.writestr("android-studio/product-info.json", b"{}")
            home = sdk.extract_archive(archive, root / "SDK with spaces")
            self.assertEqual(b"runtime", (home / "jbr/lib/中文路径.txt").read_bytes())
            self.assertTrue((home / "plugins/gemini/lib/aiplugin.jar").is_file())
            self.assertTrue((home / "product-info.json").is_file())
            self.assertFalse((home / "plugins/unrelated").exists())

    @unittest.skipIf(os.name == "nt", "Windows uses ZIP; tar symlink extraction is exercised on Unix runners")
    def test_tar_keeps_executable_permissions_and_runtime_symlinks(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            archive = root / "studio.tar.gz"
            with tarfile.open(archive, "w:gz") as package:
                java = tarfile.TarInfo("android-studio/jbr/bin/java")
                java.size, java.mode = 4, 0o755
                package.addfile(java, io.BytesIO(b"java"))
                link = tarfile.TarInfo("android-studio/jbr/bin/java-link")
                link.type, link.linkname = tarfile.SYMTYPE, "java"
                package.addfile(link)
            home = sdk.extract_archive(archive, root / "extracted")
            self.assertTrue((home / "jbr/bin/java").stat().st_mode & stat.S_IXUSR)
            # Windows ZIP distributions do not need symlinks; tar behavior is exercised on Unix runners.
            self.assertEqual(b"java", (home / "jbr/bin/java-link").read_bytes())

    def test_archive_cannot_escape_destination(self):
        for name in ["/tmp/outside", "android-studio/../../outside", "android-studio\\..\\outside"]:
            with self.subTest(name=name), self.assertRaises(ValueError):
                sdk.sdk_member(name)

    def test_wrong_cached_build_fails_without_overwriting_existing_files(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            sentinel = root / "keep.txt"
            sentinel.write_text("keep", encoding="utf-8")
            (root / "product-info.json").write_text(json.dumps({"productCode": "AI", "buildNumber": "wrong"}), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "SDK build mismatch"):
                sdk.prepare(root)
            self.assertEqual("keep", sentinel.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
