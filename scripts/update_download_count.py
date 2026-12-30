#!/usr/bin/env python3
"""Update the total Sonova download counter badge.

Sums download_count over every asset of every GitHub release and writes a
shields.io endpoint file at .github/badges/downloads.json. The README badge
reads that file, and .github/workflows/download-counter.yml runs this script
twice a day.

Usage: python3 scripts/update_download_count.py
Environment: GITHUB_TOKEN (optional, raises the API rate limit),
             GITHUB_REPOSITORY (optional, defaults to sudoRmMyLife/sonova).
"""

import json
import os
import sys
import urllib.request
from pathlib import Path

REPO = os.environ.get("GITHUB_REPOSITORY", "sudoRmMyLife/sonova")
BADGE_PATH = Path(__file__).resolve().parent.parent / ".github" / "badges" / "downloads.json"


def fetch_releases():
    releases = []
    url = f"https://api.github.com/repos/{REPO}/releases?per_page=100"
    while url:
        headers = {
            "Accept": "application/vnd.github+json",
            "User-Agent": "sonova-download-counter",
        }
        token = os.environ.get("GITHUB_TOKEN")
        if token:
            headers["Authorization"] = f"Bearer {token}"
        request = urllib.request.Request(url, headers=headers)
        with urllib.request.urlopen(request, timeout=30) as response:
            releases.extend(json.load(response))
            url = next_link(response.headers.get("Link", ""))
    return releases


def next_link(link_header):
    for part in link_header.split(","):
        section = part.split(";")
        if len(section) == 2 and section[1].strip() == 'rel="next"':
            return section[0].strip().strip("<>")
    return None


def main():
    releases = fetch_releases()
    total = 0
    for release in releases:
        count = sum(asset["download_count"] for asset in release["assets"])
        total += count
        print(f"{release['tag_name']}: {count}")
    print(f"Total downloads: {total} across {len(releases)} releases")

    badge = {
        "schemaVersion": 1,
        "label": "Downloads",
        "message": f"{total:,}",
        "color": "d9a441",
    }
    BADGE_PATH.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = BADGE_PATH.with_suffix(".json.tmp")
    tmp_path.write_text(json.dumps(badge, indent=2) + "\n", encoding="utf-8")
    tmp_path.replace(BADGE_PATH)
    print(f"Wrote {BADGE_PATH}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
