#!/usr/bin/env python3
"""Generate platform-specific GitHub release notes for LoBBY."""

from __future__ import annotations

import glob
import hashlib
import os
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from platforms import ANDROID, LINUX, PLATFORMS, WINDOWS, classify_paths  # noqa: E402

PLATFORM_LABELS = {
    ANDROID: "📱 Android",
    WINDOWS: "🪟 Windows",
    LINUX: "🐧 Linux",
}

SECTION_LABELS = {
    "all": "🌐 All platforms",
    "desktop": "💻 Windows and Linux",
    ANDROID: PLATFORM_LABELS[ANDROID],
    WINDOWS: PLATFORM_LABELS[WINDOWS],
    LINUX: PLATFORM_LABELS[LINUX],
}

SECTION_ORDER = ("all", "desktop", ANDROID, WINDOWS, LINUX)

CONVENTIONAL_COMMIT = re.compile(r"^([a-zA-Z]+)(?:\(([^)]+)\))?!?:\s*(.+)$")


def env_true(name: str, default: bool = True) -> bool:
    raw = os.environ.get(name)
    if raw is None or not raw.strip():
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def run_git(*args: str) -> str:
    return subprocess.check_output(["git", *args], text=True).strip()


def previous_release_tag() -> str | None:
    configured = os.environ.get("PREVIOUS_TAG", "").strip()
    if configured:
        return configured
    try:
        return run_git("describe", "--tags", "--abbrev=0", "--match", "v*")
    except subprocess.CalledProcessError:
        return None


def commit_paths(sha: str) -> list[str]:
    output = subprocess.check_output(
        [
            "git",
            "diff-tree",
            "--no-commit-id",
            "--name-only",
            "-r",
            "-z",
            "--root",
            sha,
        ]
    )
    return [item.decode("utf-8", "replace") for item in output.split(b"\0") if item]


def commits_since(previous_tag: str | None) -> list[tuple[str, str]]:
    pretty = "%H%x1f%s%x1e"
    if previous_tag:
        raw = run_git("log", f"{previous_tag}..HEAD", "--no-merges", f"--pretty=format:{pretty}")
    else:
        raw = run_git("log", "-n", "50", "--no-merges", f"--pretty=format:{pretty}")

    commits: list[tuple[str, str]] = []
    for record in raw.split("\x1e"):
        record = record.strip("\n")
        if not record or "\x1f" not in record:
            continue
        sha, subject = record.split("\x1f", 1)
        commits.append((sha, subject.strip()))
    # git log is newest-first; release notes read better oldest-first.
    commits.reverse()
    return commits


def format_entry(subject: str, sha: str) -> str:
    short_sha = sha[:7]
    match = CONVENTIONAL_COMMIT.match(subject)
    if not match:
        return f"- {subject} (`{short_sha}`)"
    kind, scope, message = match.groups()
    label = f"{kind.lower()}({scope})" if scope else kind.lower()
    return f"- **{label}:** {message.strip()} (`{short_sha}`)"


def file_info(files_dir: str, pattern: str, label: str) -> tuple[str, str, float]:
    matches = glob.glob(os.path.join(files_dir, pattern))
    if len(matches) != 1:
        raise SystemExit(f"Expected exactly one {label} file for {pattern}, found {matches}")
    path = matches[0]
    with open(path, "rb") as handle:
        digest = hashlib.sha256(handle.read()).hexdigest()
    size_mb = os.path.getsize(path) / (1024 * 1024)
    return os.path.basename(path), digest, size_mb


def main() -> int:
    version = os.environ["VERSION"]
    version_code = os.environ["VERSION_CODE"]
    package_version = os.environ["PACKAGE_VERSION"]
    repo = os.environ["REPO"]
    previous_tag = previous_release_tag()
    release_files = os.environ.get("RELEASE_FILES", "release-files")
    output_path = os.environ.get("RELEASE_NOTES_PATH", "release-notes.md")

    built = {
        ANDROID: env_true("ANDROID_BUILT"),
        WINDOWS: env_true("WINDOWS_BUILT"),
        LINUX: env_true("LINUX_BUILT"),
    }
    if not any(built.values()):
        raise SystemExit("No platform was built; refusing to write empty release notes.")

    active = {platform for platform in PLATFORMS if built[platform]}
    entries: dict[str, list[str]] = {section: [] for section in SECTION_ORDER}
    for sha, subject in commits_since(previous_tag):
        affected = classify_paths(commit_paths(sha)) & active
        if not affected:
            continue
        entry = format_entry(subject, sha)
        if affected == active:
            entries["all"].append(entry)
        elif affected == {WINDOWS, LINUX} and {WINDOWS, LINUX} <= active:
            entries["desktop"].append(entry)
        elif len(affected) == 1:
            entries[next(iter(affected))].append(entry)
        else:
            # A partial cross-platform change: list it under each platform.
            for platform in affected:
                entries[platform].append(entry)

    out: list[str] = [
        f"## LoBBY `v{version}` (build `{version_code}`)",
        "",
        "Local-first encrypted file sharing for Android, Windows, and Linux over your local network.",
        "",
        "### 📦 Downloads",
    ]

    if built[ANDROID]:
        name, digest, size = file_info(release_files, "*.apk", "APK")
        out.append(f"- **Android:** `{name}` ({size:.2f} MB) — SHA-256: `{digest}`")
    if built[WINDOWS]:
        name, digest, size = file_info(release_files, "*.msi", "MSI")
        out.append(f"- **Windows:** `{name}` ({size:.2f} MB) — SHA-256: `{digest}`")
    if built[LINUX]:
        name, digest, size = file_info(release_files, "*.deb", "DEB")
        out.append(f"- **Linux DEB:** `{name}` ({size:.2f} MB) — SHA-256: `{digest}`")
        name, digest, size = file_info(release_files, "*.rpm", "RPM")
        out.append(f"- **Linux RPM:** `{name}` ({size:.2f} MB) — SHA-256: `{digest}`")

    if built[WINDOWS] or built[LINUX]:
        targets = []
        if built[WINDOWS]:
            targets.append("Windows x64")
        if built[LINUX]:
            targets.append("Linux x86_64")
        out.append(f"- **Desktop package version:** `{package_version}` ({'; '.join(targets)})")

    out.extend(
        [
            "",
            "### ✨ What's new",
            "_Changes are grouped by the platforms they affect._",
        ]
    )

    if previous_tag:
        out.append(f"_Changes since [`{previous_tag}`](https://github.com/{repo}/releases/tag/{previous_tag})._")

    wrote_changes = False
    for section in SECTION_ORDER:
        if section == "desktop" and not {WINDOWS, LINUX} <= active:
            continue
        if section in PLATFORMS and not built[section]:
            continue
        section_entries = entries[section]
        if not section_entries:
            continue
        wrote_changes = True
        out.extend(["", f"#### {SECTION_LABELS[section]}"])
        out.extend(section_entries)

    if not wrote_changes:
        out.extend(["", "_No platform-specific changes; rebuilt for this release._"])

    out.extend(["", "### ✅ Verification"])
    if built[ANDROID]:
        out.append("- Android APK built and signed with the release key; shared unit tests passed.")
    if built[WINDOWS]:
        out.append("- Windows MSI installed, launched, served its identity endpoint, and uninstalled in CI.")
    if built[LINUX]:
        out.append("- Linux DEB installed, launched, served its identity endpoint, and uninstalled in CI.")
        out.append("- Linux RPM metadata and payload verified in CI.")

    if previous_tag:
        out.extend(
            [
                "",
                f"**Full Changelog:** https://github.com/{repo}/compare/{previous_tag}...v{version}",
            ]
        )

    Path(output_path).write_text("\n".join(out).strip() + "\n", encoding="utf-8")
    print(f"Wrote {output_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
