#!/usr/bin/env python3
"""Verify the assembled target JAR actually contains each compiled runtime class.

Explicitly omit only standalone proof drivers, never a substring such as
"Proof": a runtime interface may legitimately have that name.
"""
import argparse
from pathlib import Path
from zipfile import ZipFile

EXCLUDED = {
    "dev/cim/f2v/NativeRawActionReceiptActualProof.class",
    "dev/cim/f2v/NativeRawActionReceiptProof.class",
    "dev/cim/f2v/NativeRawActionReceiptProof$IO.class",
}

def verify(classes: Path, jar: Path) -> int:
    expected = {
        file.relative_to(classes).as_posix()
        for file in classes.rglob("*.class")
    } - EXCLUDED
    if not expected or "dev/cim/f2v/NativeRawCommitController$RuntimeProof.class" not in expected:
        raise ValueError("compiled runtime classes are incomplete")
    with ZipFile(jar) as archive:
        actual = set(archive.namelist())
        missing = sorted(expected - actual)
        if missing:
            raise ValueError("missing runtime classes: " + ", ".join(missing))
        bad = archive.testzip()
        if bad:
            raise ValueError("bad archive entry: " + bad)
    return len(expected)

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classes", type=Path)
    parser.add_argument("jar", type=Path)
    args = parser.parse_args()
    print(f"checked {verify(args.classes, args.jar)} runtime classes")

if __name__ == "__main__":
    main()
