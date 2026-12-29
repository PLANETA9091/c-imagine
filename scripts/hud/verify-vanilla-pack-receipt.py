#!/usr/bin/env python3
"""Verify the exact archive downloaded or reused by a stock Minecraft client."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import sys

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("downloads", type=Path)
    parser.add_argument("pack", type=Path)
    parser.add_argument("--url", required=True)
    parser.add_argument("--properties", type=Path)
    args = parser.parse_args()
    def digest(path):
        with path.open("rb") as stream:
            return hashlib.file_digest(stream, "sha1").hexdigest()
    expected = digest(args.pack)
    if args.properties:
        pins = re.findall(r"^resource-pack-sha1=([0-9a-fA-F]{40})\s*$",
                          args.properties.read_text(), re.M)
        if pins != [expected]:
            raise ValueError(f"server.properties pin differs from actual pack: {pins} != {expected}")
    matches = []
    for line in (args.downloads / "log.json").read_text().splitlines():
        try:
            row = json.loads(line)
        except json.JSONDecodeError:
            continue
        if row.get("url") == args.url:
            matches.append(row)
    if not matches:
        raise ValueError("no vanilla receipt for the exact URL")
    receipt = matches[-1]
    if receipt.get("hash") != expected:
        raise ValueError(f"vanilla receipt requested {receipt.get('hash')}, expected {expected}")
    root = args.downloads.resolve()
    file = (root / receipt["file"]["name"]).resolve()
    if not file.is_relative_to(root):
        raise ValueError("download receipt escaped client cache")
    actual = digest(file)
    if actual != expected or file.stat().st_size != args.pack.stat().st_size:
        raise ValueError(f"actual vanilla cached archive differs: {actual} != {expected}")
    print(f"PASS exact vanilla downloaded bytes sha1={expected} size={file.stat().st_size} receipt={receipt.get('time')}")
    return 0

if __name__ == "__main__":
    try:
        sys.exit(main())
    except (ValueError, KeyError, OSError) as exc:
        print(f"FAIL {exc}", file=sys.stderr)
        sys.exit(1)
