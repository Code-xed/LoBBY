#!/usr/bin/env python3
"""Classify changed files by the LoBBY platform they affect.

This is intentionally explicit: CI builds a platform only when a file that
feeds that platform changed. Shared code maps to every platform that compiles
it. Paths that do not affect a build (docs, screenshots, branding) map to no
platform at all.

Usage:
    python3 .github/scripts/platforms.py --base v0.8.107-alpha --head HEAD
"""

from __future__ import annotations

import argparse
import subprocess
import sys
from typing import Iterable

ANDROID = "android"
WINDOWS = "windows"
LINUX = "linux"

PLATFORMS = (ANDROID, WINDOWS, LINUX)
ANDROID_ONLY = frozenset({ANDROID})
WINDOWS_ONLY = frozenset({WINDOWS})
LINUX_ONLY = frozenset({LINUX})
DESKTOP = frozenset({WINDOWS, LINUX})
ALL = frozenset(PLATFORMS)
NONE = frozenset()

EXACT_FILES = {
    # Root build configuration feeds every Gradle target.
    "build.gradle.kts": ALL,
    "settings.gradle.kts": ALL,
    "gradle.properties": ALL,
    "gradlew": ALL,
    "gradlew.bat": ALL,
    # The shared module has Android and JVM targets.
    "shared/build.gradle.kts": ALL,
    # Workflow changes: release changes affect every platform, desktop CI
    # changes affect both desktop packages, Android release changes only APK.
    ".github/workflows/release.yml": ALL,
    ".github/workflows/desktop.yml": DESKTOP,
    ".github/workflows/android-build.yml": ANDROID_ONLY,
    ".github/workflows/branch-ci.yml": ANDROID_ONLY,
}

PREFIXES = (
    # Shared source sets. Order matters: more specific prefixes first.
    ("shared/src/commonMain/", ALL),
    ("shared/src/commonTest/", ALL),
    ("shared/src/androidMain/", ANDROID_ONLY),
    ("shared/src/desktopMain/", DESKTOP),
    ("shared/src/jvmMain/", DESKTOP),
    ("shared/src/iosMain/", NONE),  # iOS is not a shipped target yet.
    ("shared/", ALL),
    # Desktop app. The app code is one JVM program shared by Windows and Linux.
    ("desktopApp/icons/", LINUX_ONLY),  # Linux desktop/package icons live here.
    ("desktopApp/packaging/linux/", LINUX_ONLY),
    ("desktopApp/packaging/windows/", WINDOWS_ONLY),
    ("desktopApp/", DESKTOP),
    # Android application and browser-facing WebDAV assets. The WebDAV-UI
    # bundle now ships in both the Android app and desktop packages.
    ("app/", ANDROID_ONLY),
    ("experimental/", ANDROID_ONLY),
    ("WebDAV-UI/", ALL),
    # Gradle wrapper, version catalog, and other build infrastructure.
    ("gradle/", ALL),
    # CI helpers and any other workflow affect build orchestration.
    (".github/scripts/", ALL),
    (".github/actions/", ALL),
    (".github/workflows/", ALL),
    (".github/", NONE),
    # Non-build content.
    ("docs/", NONE),
    ("brand-assets/", NONE),
    ("sounds/", NONE),
    ("Implementation Sketches Don't Track/", NONE),
    ("theme-implementation-files-do-not-track-in-commits/", NONE),
)

CODE_SUFFIXES = (
    ".kt",
    ".kts",
    ".java",
    ".xml",
    ".gradle",
    ".properties",
    ".js",
    ".mjs",
    ".ts",
    ".tsx",
)


def classify_path(path: str) -> frozenset[str]:
    """Return the platforms affected by a repository-relative path."""
    normalized = path.replace("\\", "/")
    while normalized.startswith("./"):
        normalized = normalized[2:]

    exact = EXACT_FILES.get(normalized)
    if exact is not None:
        return exact

    if normalized.startswith("desktopApp/icons/"):
        name = normalized.rsplit("/", 1)[-1].lower()
        if "windows" in name:
            return WINDOWS_ONLY
        return LINUX_ONLY

    for prefix, platforms in PREFIXES:
        if normalized.startswith(prefix):
            return platforms

    # Unknown code is treated as shared rather than silently skipped. Unknown
    # non-code is ignored. New build modules should still be added above.
    if normalized.endswith(CODE_SUFFIXES):
        return ALL
    return NONE


def classify_paths(paths: Iterable[str]) -> set[str]:
    affected: set[str] = set()
    for path in paths:
        affected.update(classify_path(path))
    return affected


def changed_paths(base: str, head: str) -> list[str]:
    output = subprocess.check_output(
        [
            "git",
            "diff",
            "--name-only",
            "-z",
            "--diff-filter=ACDMRTUXB",
            base,
            head,
        ]
    )
    return [item.decode("utf-8", "replace") for item in output.split(b"\0") if item]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", help="Base revision; omit to build every platform.")
    parser.add_argument("--head", default="HEAD", help="Head revision (default: HEAD).")
    parser.add_argument("--json", action="store_true", help="Emit JSON instead of KEY=VALUE lines.")
    args = parser.parse_args()

    if args.base:
        paths = changed_paths(args.base, args.head)
        affected = classify_paths(paths)
        print(
            f"Comparing {args.base}..{args.head}: {len(paths)} changed file(s); "
            f"affected: {', '.join(p for p in PLATFORMS if p in affected) or 'none'}",
            file=sys.stderr,
        )
    else:
        affected = set(PLATFORMS)
        print("No base revision supplied; every platform is considered changed.", file=sys.stderr)

    if args.json:
        import json

        print(json.dumps({platform: platform in affected for platform in PLATFORMS}))
    else:
        for platform in PLATFORMS:
            print(f"{platform}={str(platform in affected).lower()}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
