#!/usr/bin/env python3
"""Compile, test and package against a local, matching Android Studio SDK."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import subprocess
import sys
import uuid
import xml.etree.ElementTree as ET
import zipfile

EXPECTED_BUILD = "AI-262.10968.63.2623.17021952"
SUPPORTED_BUILDS = (EXPECTED_BUILD, "AI-262.10968.63.2623.17128235")  # CI still downloads the pinned RC 2 SDK.
ROOT = Path(__file__).resolve().parent


def find_ide(value):
    candidates = [Path(value).expanduser()] if value else [
        Path.home() / "Applications/Android Studio.app",
        Path("/Applications/Android Studio.app"),
        Path("/opt/android-studio"),
        Path("/usr/local/android-studio"),
    ]
    for candidate in candidates:
        home = candidate / "Contents" if candidate.suffix == ".app" else candidate
        for info in [home / "product-info.json", home / "Resources/product-info.json"]:
            if info.is_file():
                return home.resolve(), json.loads(info.read_text(encoding="utf-8"))
    raise ValueError("Pass --ide-home (or set ANDROID_STUDIO_HOME) to a local Android Studio installation.")


def run(*args):
    subprocess.run([str(arg) for arg in args], cwd=ROOT, check=True)


def build(args):
    ide, info = find_ide(args.ide_home)
    actual = f"{info['productCode']}-{info['buildNumber']}"
    if actual not in SUPPORTED_BUILDS:
        raise ValueError(f"Supported Android Studio builds: {', '.join(SUPPORTED_BUILDS)}; found {actual}.")
    runtime = ide / "jbr"
    if (runtime / "Contents/Home").is_dir():
        runtime = runtime / "Contents/Home"
    suffix = ".exe" if os.name == "nt" else ""
    tools = {name: runtime / "bin" / (name + suffix) for name in ["java", "javac", "jar"]}
    for path in [*tools.values(), ide / "plugins/gemini/lib/aiplugin.jar"]:
        if not path.is_file():
            raise ValueError(f"Required SDK file missing: {path}")

    resources = ROOT / "src/main/resources"
    version = ET.parse(resources / "META-INF/plugin.xml").getroot().findtext("version")
    output = ROOT / "build" / uuid.uuid4().hex
    classes, tests = output / "classes", output / "test-classes"
    plugin_lib = output / "acp-session-diagnostics/lib"
    for path in [classes, tests, plugin_lib]:
        path.mkdir(parents=True)
    sdk = os.pathsep.join(str(path) for path in [ide / "lib/*", ide / "plugins/gemini/lib/*"])
    test_cp = os.pathsep.join([str(classes), str(tests), str(resources), sdk])
    print(f"IDE_BUILD={actual}\nPLUGIN_VERSION={version}", flush=True)

    # Argument files avoid Windows command-line length limits and preserve spaces/Unicode in paths.
    for source, destination, classpath in [
        ("main", classes, sdk), ("test", tests, os.pathsep.join([str(classes), sdk]))
    ]:
        sources = sorted((ROOT / f"src/{source}/java").rglob("*.java"))
        argfile = output / f"{source}-sources.txt"
        argfile.write_text("\n".join('"' + str(p).replace("\\", "/") + '"' for p in sources), encoding="utf-8")
        run(tools["javac"], "--release", "21", "-encoding", "UTF-8", "-proc:none",
            "-classpath", classpath, "-d", destination, "@" + str(argfile))

    test_names = sorted(p.stem for p in (ROOT / "src/test/java/local/acp/diagnostics").glob("*Test.java"))
    passed, skipped = [], []
    for name in [*test_names, "PanelLayoutReview"]:
        window_test = name == "WindowOwnerTest"
        if window_test and args.headless:
            skipped.append(name)
            print(f"SKIPPED={name} (--headless)", flush=True)
            continue
        run(tools["java"], f"-Djava.awt.headless={str(not window_test).lower()}", "-classpath", test_cp,
            "local.acp.diagnostics." + name)
        passed.append(name)

    plugin_jar = plugin_lib / "acp-session-diagnostics.jar"
    run(tools["jar"], "--create", "--file", plugin_jar, "-C", classes, ".", "-C", resources, ".")
    archive = output / f"acp-session-diagnostics-{version}.zip"
    with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED) as package:
        package.write(plugin_jar, "acp-session-diagnostics/lib/acp-session-diagnostics.jar")
    checksum = hashlib.sha256(archive.read_bytes()).hexdigest()
    archive.with_suffix(".zip.sha256").write_text(f"{checksum}  {archive.name}\n", encoding="utf-8")
    result = {
        "ideBuild": actual, "pluginVersion": version,
        "platform": platform.system(), "architecture": platform.machine(),
        "testsPassed": passed, "testsSkipped": skipped,
        "package": archive.name, "sha256": checksum,
    }
    (output / "build-result.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
            summary.write(f"## Plugin {version} — {platform.system()} {platform.machine()}\n\n")
            summary.write(f"- IDE: `{actual}`\n- Passed: {len(passed)}\n- Skipped: {', '.join(skipped) or 'none'}\n")
            summary.write(f"- Package SHA-256: `{checksum}`\n\n")
            summary.write("This run verifies compilation, automated tests and packaging. Native Agent interaction requires IDE acceptance testing.\n")
    print(f"TESTS_PASSED={len(passed)}\nTESTS_SKIPPED={len(skipped)}")
    print(f"PLUGIN_ZIP={archive}\nPLUGIN_JAR={plugin_jar}")
    print("Compilation, selected regression tests and packaging passed. IDE loading and agent delivery are not tested.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ide-home", default=os.environ.get("ANDROID_STUDIO_HOME"))
    parser.add_argument("--headless", action="store_true", help="Skip the AWT window ownership test (requires a desktop).")
    args = parser.parse_args()
    try:
        build(args)
    except (ValueError, OSError, subprocess.CalledProcessError, KeyError, ET.ParseError) as error:
        print(f"BUILD_FAILED: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
