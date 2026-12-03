#!/usr/bin/env python3
"""Prepare a checksum-verified, minimal build SDK; never launch or configure the IDE."""

import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
import platform
import shutil
import subprocess
import sys
import tarfile
import tempfile
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build import EXPECTED_BUILD, find_ide

MANIFEST = Path(__file__).with_name("android-studio.json")
SDK_PARTS = ("lib", "jbr", "plugins/gemini/lib")
PRODUCT_INFO = ("product-info.json", "Resources/product-info.json")


def platform_key():
    arch = platform.machine().lower()
    arch = {"amd64": "x86_64", "aarch64": "arm64"}.get(arch, arch)
    return f"{platform.system().lower()}-{arch}"


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verify_archive(path, expected):
    actual = sha256(path)
    if actual != expected:
        raise ValueError(f"Archive SHA-256 mismatch: expected {expected}; got {actual}. Not extracting.")


def sdk_member(name):
    path = PurePosixPath(name)
    if path.is_absolute() or ".." in path.parts or "\\" in name:
        raise ValueError(f"Unsafe archive member: {name}")
    if not path.parts or path.parts[0] != "android-studio":
        return False
    relative = path.relative_to("android-studio").as_posix()
    return relative in PRODUCT_INFO or any(relative == part or relative.startswith(part + "/") for part in SDK_PARTS)


def extract_archive(archive, destination):
    if archive.name.endswith(".zip"):
        with zipfile.ZipFile(archive) as package:
            for member in package.infolist():
                if sdk_member(member.filename):
                    package.extract(member, destination)
    elif archive.name.endswith(".tar.gz"):
        with tarfile.open(archive, "r|gz") as package:
            package.extractall(destination, members=(m for m in package if sdk_member(m.name)), filter="data")
    else:
        raise ValueError(f"Unsupported SDK archive: {archive.name}")
    return destination / "android-studio"


def copy_mac_sdk(archive, destination):
    mount = destination / "mount"
    mount.mkdir()
    subprocess.run(["hdiutil", "attach", str(archive), "-readonly", "-nobrowse", "-mountpoint", str(mount)], check=True)
    try:
        apps = list(mount.glob("*.app/Contents"))
        if len(apps) != 1:
            raise ValueError("Expected exactly one Android Studio app in the disk image.")
        sdk = destination / "android-studio"
        sdk.mkdir()
        for part in SDK_PARTS:
            shutil.copytree(apps[0] / part, sdk / part, symlinks=True)
        for part in PRODUCT_INFO:
            source = apps[0] / part
            if source.is_file():
                target = sdk / part
                target.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(source, target)
        return sdk
    finally:
        subprocess.run(["hdiutil", "detach", str(mount)], check=True)


def validate_sdk(destination):
    home, info = find_ide(str(destination))
    actual = f"{info['productCode']}-{info['buildNumber']}"
    if actual != EXPECTED_BUILD:
        raise ValueError(f"SDK build mismatch: expected {EXPECTED_BUILD}; found {actual}.")
    runtime = home / "jbr"
    if (runtime / "Contents/Home").is_dir():
        runtime = runtime / "Contents/Home"
    suffix = ".exe" if platform.system() == "Windows" else ""
    for required in [home / "plugins/gemini/lib/aiplugin.jar", *(runtime / "bin" / (tool + suffix) for tool in ("java", "javac", "jar"))]:
        if not required.is_file():
            raise ValueError(f"SDK file missing: {required}")
    print(f"SDK_BUILD={actual}\nSDK_HOME={home}", flush=True)


def prepare(destination):
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    if manifest["build"] != EXPECTED_BUILD:
        raise ValueError("Update the SDK manifest and build.py together; expected builds differ.")
    key = platform_key()
    if key not in manifest["archives"]:
        raise ValueError(f"No pinned SDK archive for {key}.")
    if destination.exists():
        validate_sdk(destination)
        return
    destination.parent.mkdir(parents=True, exist_ok=True)
    spec = manifest["archives"][key]
    with tempfile.TemporaryDirectory(prefix="studio-sdk-", dir=destination.parent) as temporary:
        work = Path(temporary)
        archive = work / spec["url"].rsplit("/", 1)[1]
        print(f"Downloading {key}: {spec['url']}", flush=True)
        subprocess.run(["curl", "--fail", "--location", "--silent", "--show-error", "--retry", "3", "--connect-timeout", "30", "--max-time", "1200", "--output", str(archive), spec["url"]], check=True)
        verify_archive(archive, spec["sha256"])
        print(f"SDK_ARCHIVE_SHA256={spec['sha256']}", flush=True)
        sdk = copy_mac_sdk(archive, work) if archive.suffix == ".dmg" else extract_archive(archive, work)
        validate_sdk(sdk)
        sdk.rename(destination)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--destination", type=Path, required=True)
    args = parser.parse_args()
    if sys.version_info < (3, 12):
        parser.error("SDK preparation requires Python 3.12+ for safe tar extraction. build.py can still use older Python 3 versions.")
    try:
        prepare(args.destination.resolve())
    except (ValueError, OSError, KeyError, subprocess.CalledProcessError, tarfile.TarError, zipfile.BadZipFile) as error:
        print(f"SDK_PREPARATION_FAILED: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
