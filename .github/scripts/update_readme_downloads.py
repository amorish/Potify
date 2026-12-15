#!/usr/bin/env python3
"""Updates the Direct APK Downloads table in README.md for a stable GitHub release."""
import argparse
import re
from pathlib import Path

START_MARKER = "<!-- RELEASE_LINKS_START -->"
END_MARKER = "<!-- RELEASE_LINKS_END -->"


def render_section(repo: str, tag: str, version: str) -> str:
    base = f"https://github.com/{repo}/releases/download/{tag}"
    return "\n".join([
        START_MARKER,
        f"### Direct APK Downloads (Latest Release: `{tag}`)",
        "",
        "| Architecture | Description | Direct Download |",
        "| :--- | :--- | :--- |",
        f"| **ARMv8 (`arm64-v8a`)** | Modern 64-bit Android phones & tablets (recommended) | [`Potify-{version}-arm64.apk`]({base}/Potify-{version}-arm64.apk) |",
        f"| **ARMv7 (`armeabi-v7a`)** | Older 32-bit Android devices | [`Potify-{version}-arm32.apk`]({base}/Potify-{version}-arm32.apk) |",
        f"| **Universal** | Both ARMv8 + ARMv7 in one APK | [`Potify-{version}-universal.apk`]({base}/Potify-{version}-universal.apk) |",
        f"| **Android TV** | TV build | [`Potify-{version}-TV.apk`]({base}/Potify-{version}-TV.apk) |",
        END_MARKER,
    ])


def update_readme(readme_path: Path, repo: str, tag: str, version: str) -> bool:
    content = readme_path.read_text(encoding="utf-8")
    pattern = re.compile(
        re.escape(START_MARKER) + r".*?" + re.escape(END_MARKER),
        re.DOTALL,
    )
    if not pattern.search(content):
        raise ValueError(f"Markers {START_MARKER} ... {END_MARKER} not found in {readme_path}")
    updated = pattern.sub(render_section(repo, tag, version), content, count=1)
    if updated == content:
        return False
    readme_path.write_text(updated, encoding="utf-8")
    return True


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--readme", type=Path, default=Path("README.md"))
    args = parser.parse_args()

    changed = update_readme(args.readme, args.repo, args.tag, args.version)
    print(f"README updated for {args.tag}: changed={changed}")


if __name__ == "__main__":
    main()
