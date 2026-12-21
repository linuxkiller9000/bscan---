#!/usr/bin/env python3
"""Write the prepared manifest entry and its pinned test for one chosen base.

A phone on 0.6.3 or 0.6.4 reads only the legacy single-patch fields, so the published entry can name exactly one of
them; the other base takes the whole APK. Which base to name depends on which build is on his phone, and that is a
one-line choice here:

    python3 tools/release-entry.py --base 64        # legacy fields name 0.6.4 (default)
    python3 tools/release-entry.py --base 63        # legacy fields name 0.6.3

Both patches stay in the array either way, so from 0.6.5 onward the choice stops mattering. The script rewrites the
manifest block in docs/RELEASE-0.6.5.md, the size and hash rows above it, and the pinned test that parses that exact
block - from the real files, never from numbers typed by hand.
"""
import argparse
import hashlib
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
DOC = os.path.join(REPO, "docs", "RELEASE-0.6.5.md")
TEST = os.path.join(REPO, "android", "app", "src", "test", "java", "com", "bscan", "app", "feature", "update",
                    "PreparedManifestEntryTest.kt")
RESOURCE = os.path.join(REPO, "android", "app", "src", "test", "resources", "prepared-update-entry.json")
BASE_URL = "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/"
BASES = {
    63: {"name": "0.6.3", "sha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
         "apk": "/tmp/dl-v0.6.3.apk", "patch": "/tmp/delta-63-65.patch"},
    64: {"name": "0.6.4", "sha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
         "apk": "/tmp/dl-v0.6.4.apk", "patch": "/tmp/delta-64-65.patch"},
}


def sha(path):
    with open(path, "rb") as handle:
        return hashlib.sha256(handle.read()).hexdigest()


def entry_for(base, apk, patches):
    chosen = patches[base]
    return {
        "versionCode": 65,
        "versionName": "0.6.5",
        "apkUrl": BASE_URL + "BScan-v0.6.5.apk",
        "apkBytes": os.path.getsize(apk),
        "sha256": sha(apk),
        "patchFromVersionCode": base,
        "patchFromSha256": BASES[base]["sha256"],
        "patchUrl": BASE_URL + "BScan-v%s-to-v0.6.5.patch" % BASES[base]["name"],
        "patchBytes": os.path.getsize(chosen),
        "patchSha256": sha(chosen),
        "patches": [
            {"fromVersionCode": b, "fromSha256": BASES[b]["sha256"],
             "url": BASE_URL + "BScan-v%s-to-v0.6.5.patch" % BASES[b]["name"],
             "bytes": os.path.getsize(patches[b]), "sha256": sha(patches[b])}
            for b in sorted(patches, reverse=True)
        ],
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", type=int, choices=sorted(BASES), default=64)
    parser.add_argument("--apk", default="/tmp/BScan-v0.6.5.apk")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    for path in [args.apk] + [b["patch"] for b in BASES.values()]:
        if not os.path.exists(path):
            print("missing: " + path)
            return 2
    patches = {b: BASES[b]["patch"] for b in BASES}
    entry = entry_for(args.base, args.apk, patches)
    block = json.dumps(entry, indent=2)

    if args.dry_run:
        print(block)
        return 0

    doc = open(DOC, encoding="utf-8").read()
    doc = re.sub(r"\| APK \|.*", "| APK | `BScan-v0.6.5.apk`, %s bytes, versionCode 65, sha256 `%s…%s` |" % (
        format(entry["apkBytes"], ","), entry["sha256"][:8], entry["sha256"][-6:]), doc)
    for b in sorted(BASES, reverse=True):
        item = next(p for p in entry["patches"] if p["fromVersionCode"] == b)
        doc = re.sub(r"\| patch from the published %s \|.*" % re.escape(BASES[b]["name"]),
                     "| patch from the published %s | `BScan-v%s-to-v0.6.5.patch`, %s bytes, sha256 `%s…%s` |" % (
                         BASES[b]["name"], BASES[b]["name"], format(item["bytes"], ","),
                         item["sha256"][:8], item["sha256"][-6:]), doc)
    doc = re.sub(r"```json\n.*?\n```", "```json\n" + block + "\n```", doc, flags=re.S)
    open(DOC, "w", encoding="utf-8").write(doc)

    test = open(TEST, encoding="utf-8").read()
    test = re.sub(r'(private val prepared = """\n)(.*?)(\n    """\.trimIndent\(\))',
                  lambda m: m.group(1) + block + m.group(3), test, flags=re.S)
    test = re.sub(r'assertEquals\("[0-9a-f]{64}", m\.sha256\)', 'assertEquals("%s", m.sha256)' % entry["sha256"], test)
    test = re.sub(r'assertEquals\([\d_]+L, m\.apkBytes\)', 'assertEquals(%dL, m.apkBytes)' % entry["apkBytes"], test)
    for b in sorted(BASES):
        item = next(p for p in entry["patches"] if p["fromVersionCode"] == b)
        test = re.sub(r'assertEquals\([\d_]+L, from%d\.bytes\)' % b,
                      'assertEquals(%dL, from%d.bytes)' % (item["bytes"], b), test)
    open(TEST, "w", encoding="utf-8").write(test)
    os.makedirs(os.path.dirname(RESOURCE), exist_ok=True)
    open(RESOURCE, "w", encoding="utf-8").write(block + "\n")

    print("prepared entry now names %s as the legacy base; both bases are in the array" % BASES[args.base]["name"])
    print("  APK    %s bytes  %s" % (format(entry["apkBytes"], ","), entry["sha256"]))
    for item in entry["patches"]:
        print("  from %d  %s bytes  %s" % (item["fromVersionCode"], format(item["bytes"], ","), item["sha256"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
