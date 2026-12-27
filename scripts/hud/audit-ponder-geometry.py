#!/usr/bin/env python3
"""Verify the independently observed native Ponder entity geometry sidecar.

No source mesh is generated here. Distinguish authored native geometry receipts,
explicit no-renderer results, unsupported layers/errors, and missing observations.
The report is a source-side gate, not evidence that the target renders them.
"""
import argparse
import collections
import hashlib
import json
import math
import pathlib
import re
import sys


def audit(receipt: pathlib.Path):
    folder = receipt.parent / "native-entity-meshes"
    status = collections.Counter()
    errors = []
    observed = collections.defaultdict(set)
    meshes = {}
    seen_frames = 0
    source_finished = False
    for line in receipt.read_text().splitlines():
        row = json.loads(line)
        if row.get("type") == "failure":
            errors.append(f"source failed: {row.get('error')}")
        if row.get("type") == "end":
            source_finished = row.get("reason") == "source_finished"
        if row.get("type") != "frame":
            continue
        seen_frames += 1
        for element in row["elements"]:
            for block in element.get("blocks", []):
                if "nativeBlockEntity" not in block:
                    continue
                location = f"{element['id']}:{block['x']},{block['y']},{block['z']}"
                mesh = block.get("nativeEntityMesh")
                if not isinstance(mesh, dict):
                    status["missing"] += 1
                    errors.append(f"sample {row['sample']} {location}: missing geometry receipt")
                    continue
                state = mesh.get("status", "missing_status")
                status[state] += 1
                if state == "no_renderer":
                    if mesh.get("mesh") or mesh.get("quads") or mesh.get("unresolved"):
                        errors.append(f"{location}: inconsistent no-renderer receipt")
                    continue
                if state != "captured" or mesh.get("unresolved", 1) != 0:
                    errors.append(f"sample {row['sample']} {location}: {state}")
                    continue
                key = mesh.get("mesh", "")
                if not re.fullmatch(r"[a-f0-9]{64}", key):
                    errors.append(f"{location}: invalid geometry identity")
                    continue
                observed[location].add(key)
                if key not in meshes:
                    data = (folder / f"{key}.tsv").read_bytes()
                    if hashlib.sha256(data).hexdigest() != key:
                        errors.append(f"{key}: geometry digest mismatch")
                    geometry = data.decode("utf-8").splitlines()
                    if not geometry:
                        errors.append(f"{key}: empty geometry")
                    for i, face in enumerate(geometry):
                        fields = face.split("\t")
                        if len(fields) < 35 or not fields[0] or fields[1] not in ("0", "1"):
                            errors.append(f"{key}:{i}: invalid face schema")
                            continue
                        try:
                            int(fields[2])
                            nums = [float(v) for v in fields[3:35]]
                            if not all(math.isfinite(n) for n in nums):
                                raise ValueError("nonfinite")
                        except ValueError:
                            errors.append(f"{key}:{i}: invalid numeric fields")
                        if fields[0].startswith("~") and not (folder / "textures" / (fields[0][1:] + ".png")).is_file():
                            errors.append(f"{key}:{i}: missing captured native sprite")
                    meshes[key] = len(geometry)
                if meshes[key] != mesh.get("quads"):
                    errors.append(f"{key}: quad count mismatch")
    if not seen_frames or not source_finished or not meshes:
        errors.append("missing complete, nonempty source story geometry")
    return {
        "source_finished": source_finished, "source_frames": seen_frames,
        "entity_observations": dict(status), "unique_meshes": len(meshes),
        "unique_quads": sum(meshes.values()),
        "distinct_geometry_per_location": {k: len(v) for k, v in observed.items()},
        "errors": errors[:32], "error_count": len(errors),
        "target_render_measured": False,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("receipt", type=pathlib.Path)
    args = parser.parse_args()
    result = audit(args.receipt)
    print(json.dumps(result, indent=2))
    return int(bool(result["error_count"]))


if __name__ == "__main__":
    sys.exit(main())
