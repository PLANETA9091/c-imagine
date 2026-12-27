#!/usr/bin/env python3
"""Find rigid geometry groups in real native entity render output.

Correspondence is certified by unchanged ordered sprite/UV/shade/tint and by
vertex-distance preservation over *every* captured pose. RGB, alpha, light
and layer properties are tracked separately and never assumed constant.
This is a loss-bounded geometry study, not a target renderer or a coverage gate.
"""
import argparse
import collections
import hashlib
import json
from pathlib import Path
import numpy as np

# QuadDump serializes positions to 4 decimals in 1/16-block model coordinates.
# Two rounded endpoints plus both samples require a conservative bound.
PAIR_TOL = 0.0004
FIT_TOL = 0.00025


def read_mesh(path):
    rows = [r.split("\t") for r in path.read_text().splitlines()]
    pos = np.array([[[float(r[3 + i * 5 + j]) for j in range(3)]
                     for i in range(4)] for r in rows], dtype=np.float64)
    uv = tuple((tuple(r[:3]), tuple(r[6:8] + r[11:13] + r[16:18] + r[21:23])) for r in rows)
    # Includes the actual RGB/alpha/layer/light tail, not merely a material name.
    appearance = [tuple(r[23:]) for r in rows]
    if not np.isfinite(pos).all():
        raise ValueError(f"{path}: nonfinite geometry")
    return pos, uv, appearance


def rigid_fit(reference, candidate):
    a = reference.reshape(-1, 3)
    b = candidate.reshape(-1, 3)
    ca, cb = a.mean(0), b.mean(0)
    u, s, vt = np.linalg.svd((a - ca).T @ (b - cb))
    if s[1] < 1e-8:
        raise ValueError("degenerate surface correspondence")
    if np.linalg.det(u @ vt) < 0:
        u[:, -1] *= -1
    r = u @ vt
    t = cb - ca @ r
    residual = float(np.linalg.norm(a @ r + t - b, axis=1).max())
    m = np.eye(4)
    m[:3, :3] = r.T
    m[:3, 3] = t / 16  # block units; native capture vertices are in model units.
    return m, residual


def factor(meshes):
    base, signature, _ = meshes[0][1]
    n = len(base)
    if n == 0:
        raise ValueError("no geometry")
    for identity, (pos, other, appearance) in meshes:
        if pos.shape != base.shape or signature != other:
            raise ValueError(f"{identity}: native face correspondence not stable")
    allpos = np.stack([m[1][0] for m in meshes])
    # Exact same-face and cross-face distances across all poses. A face that
    # deforms may not be classified as rigid even if its neighbors do.
    def invariant(i, j):
        d = np.linalg.norm(allpos[:, i, :, None, :] - allpos[:, j, None, :, :], axis=-1)
        return bool(np.max(np.abs(d - d[0])) <= PAIR_TOL)
    if not all(invariant(i, i) for i in range(n)):
        raise ValueError("native faces deform; rigid-only representation refused")
    groups = []
    for i in range(n):
        for group in groups:
            if all(invariant(i, j) for j in group):
                group.append(i)
                break
        else:
            groups.append([i])
    out = {"reference": meshes[0][0], "native_faces": n, "native_meshes": len(meshes),
           "groups": [], "poses": {}, "max_residual_block_units": 0.0,
           "target_render_measured": False}
    for group in groups:
        appearance_keys = set()
        for identity, (pos, _, appearance) in meshes:
            m, err = rigid_fit(base[group], pos[group])
            if err > FIT_TOL:
                raise ValueError(f"{identity}: rigid reconstruction residual {err}")
            out["max_residual_block_units"] = max(out["max_residual_block_units"], err / 16)
            raw = json.dumps([appearance[i] for i in group], separators=(",", ":"))
            appearance_key = hashlib.sha256(raw.encode()).hexdigest()
            appearance_keys.add(appearance_key)
            out["poses"].setdefault(identity, []).append({
                "matrix_column_major": m.flatten(order="F").tolist(),
                "appearance": appearance_key,
            })
        out["groups"].append({"faces": group, "distinct_appearances": len(appearance_keys)})
    return out


def materialize_groups(root, factorization, out):
    """Emit reference-coordinate face streams with each observed appearance.

    All geometry rows use the original reference pose's exact coordinates.
    All appearances use their own observed source tail — never a guessed tint.
    Pose matrices and appearance identities remain separate.
    """
    import shutil
    out.mkdir(parents=True, exist_ok=True)
    reference = (root / (factorization["reference"] + ".tsv")).read_text().splitlines()
    for identity, pose in factorization["poses"].items():
        rows = (root / (identity + ".tsv")).read_text().splitlines()
        for ordinal, group in enumerate(factorization["groups"]):
            part = pose[ordinal]
            assembled = []
            for face in group["faces"]:
                original = reference[face].split("\t")
                observed = rows[face].split("\t")
                # UV and connectivity already checked in the correspondence gate.
                assembled.append("\t".join(original[:23] + observed[23:]))
            text = "\n".join(assembled) + "\n"
            content_hash = hashlib.sha256(text.encode()).hexdigest()
            part["model_mesh"] = content_hash
            dest = out / (content_hash + ".tsv")
            if dest.exists() and dest.read_text() != text:
                raise ValueError("appearance geometry identity collision")
            if not dest.exists():
                dest.write_text(text)
    if (root / "textures").is_dir():
        shutil.copytree(root / "textures", out / "textures", dirs_exist_ok=True)
    if (root / "sprite-aliases.tsv").is_file():
        shutil.copyfile(root / "sprite-aliases.tsv", out / "sprite-aliases.tsv")
    factorization["unique_appearance_meshes"] = len(list(out.glob("*.tsv")))


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("receipt", type=Path)
    p.add_argument("output", type=Path)
    p.add_argument("--appearance-dir", type=Path)
    args = p.parse_args()
    ids = list(dict.fromkeys(
        b["nativeEntityMesh"]["mesh"]
        for line in args.receipt.read_text().splitlines()
        for e in json.loads(line).get("elements", [])
        for b in e.get("blocks", [])
        if b.get("nativeEntityMesh", {}).get("status") == "captured"
    ))
    if len(ids) < 2:
        raise ValueError("non-vacuous changing-geometry study needs multiple poses")
    root = args.receipt.parent / "native-entity-meshes"
    result = factor([(identity, read_mesh(root / f"{identity}.tsv")) for identity in ids])
    if args.appearance_dir is not None:
        materialize_groups(root, result, args.appearance_dir)
    args.output.write_text(json.dumps(result, indent=2))
    print(json.dumps({k: v for k, v in result.items() if k != "poses"}, indent=2))


if __name__ == "__main__":
    main()
