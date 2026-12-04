#!/usr/bin/env python3
"""Independent oracle for Ecologics 2.3.3 SquirrelModel.setupAnim and its rest pose.

Shares no code with the Java harness. Every formula below was transcribed by hand from
`javap -p -c` of samebutdifferent/ecologics/client/model/SquirrelModel.class and of
net/minecraft/client/model/geom/ModelPart and net/minecraft/util/Mth in the NeoForge 21.1.265 merged
jar. Byte offsets in the comments refer to that javap output.

Inputs per case: limbSwing L, limbSwingAmount A, ageInTicks T (unused by setupAnim), netHeadYaw Y
and headPitch P (degrees), baby flag. Only isBaby() is read from the entity (javap: the two
invokevirtual Squirrel.isBaby call sites).

Checks, per case:
  1. every ModelPart pose field (x, y, z, xRot, yRot, zRot) against the hand-derived formula;
  2. the world transform of every part, composed down the hierarchy with explicit 3x3 rotation
     matrices (Rz * Ry * Rx, the Z,Y,X order), against the Java display transform (t, q);
  3. the rest pose against createBodyLayer (rest.csv, written before any setupAnim).

Mth.cos is a 65536-entry table in 1.21.1 (javap Mth.cos: index = (int)(x*10430.378f + 16384.0f) & 65535,
table = (float)Math.sin(i*pi*2.0/65536.0) per lambda$static$0). The oracle emulates it with float32
rounding. --exact-cos replaces it with math.cos for an informational comparison only.

Usage: python3 -I squirrel_setupanim_oracle.py <csv_dir> <cases.tsv> [--exact-cos]
Exit status 0 only if every case behaves as its expect column says (match or mismatch).
"""

import csv
import math
import os
import struct
import sys

TOL = 1e-5  # pixels for x, y, z; radians for rotations; blocks for world translation
DEG = 0.017453292  # ldc 0.017453292f (SquirrelModel.setupAnim, offsets 45-54 and 58-66)
TO_RAD = 0.017453292519943295  # Math.toRadians factor used by the JDK


def f32(v):
    return struct.unpack("f", struct.pack("f", v))[0]


SIN_TABLE = [f32(math.sin(i * math.pi * 2.0 / 65536.0)) for i in range(65536)]


def mth_cos_table(x):
    """Mth.cos(float) as javap shows it: SIN[(int)(x*10430.378f + 16384.0f) & 65535]."""
    x = f32(x)
    t = f32(f32(x * f32(10430.378)) + f32(16384.0))
    return SIN_TABLE[int(t) & 65535]


def rad(d):
    return d * TO_RAD  # Math.toRadians(d)


# Rest pose from createBodyLayer (offsets 14-588). PartPose.offset(x, y, z) unless noted.
# Tree: root -> {head, body}; body -> {leftArm, rightArm, leftLeg, rightLeg, tail};
#       leftLeg -> leftThigh -> leftFoot; rightLeg -> rightThigh -> rightFoot.
REST = {
    # name: (parent, x, y, z, xRot, yRot, zRot)
    "root": (None, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
    "head": ("root", 0.0, 18.0, -3.8333, 0.0, 0.0, 0.0),        # offsets 109-114
    "body": ("root", 0.0, 18.5, 2.0, 0.0, 0.0, 0.0),           # offsets 155-159
    "leftArm": ("body", 3.0, 0.5, -3.5, 0.0, 0.0, 0.0),        # offsets 198-204
    "rightArm": ("body", -3.0, 0.5, -3.5, 0.0, 0.0, 0.0),      # offsets 251-257
    "leftLeg": ("body", 0.0, 5.5, -2.0, 0.0, 0.0, 0.0),        # offsets 271-276
    "leftThigh": ("leftLeg", 3.0, -4.0, 4.5, 0.0, 0.0, 0.0),   # offsets 319-325
    "leftFoot": ("leftThigh", 0.0, 3.5, 3.0, 0.0, 0.0, 0.0),   # offsets 367-372
    "rightLeg": ("body", 0.0, 5.5, -2.0, 0.0, 0.0, 0.0),       # offsets 386-391
    "rightThigh": ("rightLeg", -3.0, -4.0, 4.5, 0.0, 0.0, 0.0),  # offsets 441-447
    "rightFoot": ("rightThigh", 0.0, 3.5, 1.5, 0.0, 0.0, 0.0),   # offsets 496-501
    "tail": ("body", 0.0, -2.5, 4.0, -0.7854, 0.0, 0.0),       # offsetAndRotation, offsets 573-582
}
ORDER = ["root", "head", "body", "leftArm", "rightArm", "leftLeg", "leftThigh", "leftFoot",
         "rightLeg", "rightThigh", "rightFoot", "tail"]


def expected_pose(L, A, Y, P, baby, cos=mth_cos_table):
    """Pose fields of every part after SquirrelModel.setupAnim(entity, L, A, T, Y, P)."""
    # offsets 0-21: body.getAllParts().forEach(resetPose); head.resetPose(). Every part starts at REST.
    pose = {n: list(REST[n][1:]) for n in ORDER}  # [x, y, z, xRot, yRot, zRot]
    # offsets 24-43: local7 = 0.1f; local8 = isBaby ? L / 3.0f : L
    Lp = (L / 3.0) if baby else L
    k = 1 if baby else 2  # offsets 118-130: isBaby ? 1 : 2

    # head: xRot = P*DEG (45-54); yRot = Y*DEG (58-66)
    #       xRot += cos(rad(-45)+Lp) * 0.1 * 0.8 * A (73-99)
    #       y += (-1 - cos(Lp)) * k * A (102-135); z += 1.0 * A (138-150)
    pose["head"][3] = P * DEG + cos(rad(-45) + Lp) * 0.1 * 0.8 * A
    pose["head"][4] = Y * DEG
    pose["head"][1] = REST["head"][2] + (-1.0 - cos(Lp)) * k * A
    pose["head"][2] = REST["head"][3] + 1.0 * A

    # body: xRot += (rad(10) - cos(rad(-30)+Lp)) * 3.5 * 0.1 * A (153-195)
    #       y += (-1 - cos(Lp)) * 2 * A (198-219)
    pose["body"][3] = REST["body"][4] + (rad(10) - cos(rad(-30) + Lp)) * 3.5 * 0.1 * A
    pose["body"][1] = REST["body"][2] + (-1.0 - cos(Lp)) * 2.0 * A

    # leftArm: xRot += (rad(-15) - cos(rad(-35)+Lp)) * 7.5 * 0.1 * A (222-263)
    #          yRot += rad(-5) (268-283)
    #          zRot += (rad(-15) - cos(Lp)) * 2 * 0.1 * A (288-319)
    #          z += (0.5 + cos(Lp)) * 0.1 * 0.05 * A (324-348)
    pose["leftArm"][3] = REST["leftArm"][4] + (rad(-15) - cos(rad(-35) + Lp)) * 7.5 * 0.1 * A
    pose["leftArm"][4] = REST["leftArm"][5] + rad(-5)
    pose["leftArm"][5] = REST["leftArm"][6] + (rad(-15) - cos(Lp)) * 2.0 * 0.1 * A
    pose["leftArm"][2] = REST["leftArm"][3] + (0.5 + cos(Lp)) * 0.1 * 0.05 * A

    # rightArm: xRot += (rad(-15) - cos(rad(-45)+Lp)) * 7.5 * 0.1 * A (353-393)
    #           yRot += rad(-5) (398-413)
    #           zRot += (rad(15) - cos(Lp)) * 2 * 0.1 * A (418-449)
    #           z += (0.5 + cos(rad(-25)+Lp)) * 0.1 * 0.05 * A (454-486)
    pose["rightArm"][3] = REST["rightArm"][4] + (rad(-15) - cos(rad(-45) + Lp)) * 7.5 * 0.1 * A
    pose["rightArm"][4] = REST["rightArm"][5] + rad(-5)
    pose["rightArm"][5] = REST["rightArm"][6] + (rad(15) - cos(Lp)) * 2.0 * 0.1 * A
    pose["rightArm"][2] = REST["rightArm"][3] + (0.5 + cos(rad(-25) + Lp)) * 0.1 * 0.05 * A

    # leftLeg: not written by setupAnim (no putfield on leftLeg in offsets 397-981).

    # leftThigh: xRot += (rad(45) - cos(rad(-45)+Lp)) * 6.5 * 0.1 * A (491-532)
    #            y += (-3.0 * 0.1 * 7.0) * A (537-554)
    #            z += cos(rad(-35)+Lp) * 0.1 * 0.1 * A (558-587)
    pose["leftThigh"][3] = REST["leftThigh"][4] + (rad(45) - cos(rad(-45) + Lp)) * 6.5 * 0.1 * A
    pose["leftThigh"][1] = REST["leftThigh"][2] + (-3.0 * 0.1 * 7.0) * A
    pose["leftThigh"][2] = REST["leftThigh"][3] + cos(rad(-35) + Lp) * 0.1 * 0.1 * A

    # leftFoot: xRot += (rad(25) + cos(rad(-125)+Lp)) * 6.0 * 0.1 * A (591-632)
    #           y += (-1.0 * 0.1 * 2) * A (636-653)
    #           z += (-0.5 + cos(Lp)) * 0.1 * 0.025 * A (657-682)
    pose["leftFoot"][3] = REST["leftFoot"][4] + (rad(25) + cos(rad(-125) + Lp)) * 6.0 * 0.1 * A
    pose["leftFoot"][1] = REST["leftFoot"][2] + (-1.0 * 0.1 * 2.0) * A
    pose["leftFoot"][2] = REST["leftFoot"][3] + (-0.5 + cos(Lp)) * 0.1 * 0.025 * A

    # rightLeg: y += (-1.0 * 0.1) * A (686-701). No other write.
    pose["rightLeg"][1] = REST["rightLeg"][2] + (-1.0 * 0.1) * A

    # rightThigh: xRot += (rad(45) - cos(rad(-25)+Lp)) * 6.5 * 0.1 * A (705-747)
    #             y += (-2.0 * 0.1 * 7.0) * A (751-769)
    #             z += cos(rad(-35)+Lp) * 0.1 * 0.1 * A (773-802)
    pose["rightThigh"][3] = REST["rightThigh"][4] + (rad(45) - cos(rad(-25) + Lp)) * 6.5 * 0.1 * A
    pose["rightThigh"][1] = REST["rightThigh"][2] + (-2.0 * 0.1 * 7.0) * A
    pose["rightThigh"][2] = REST["rightThigh"][3] + cos(rad(-35) + Lp) * 0.1 * 0.1 * A

    # rightFoot: xRot += (rad(15) + cos(rad(-85)+Lp)) * 6.0 * 0.1 * A (806-847)
    #            y += (-1.0 * 0.1 * 2) * A (851-868)
    #            z += (-0.5 + cos(Lp)) * 0.1 * 0.025 * A (872-897)
    pose["rightFoot"][3] = REST["rightFoot"][4] + (rad(15) + cos(rad(-85) + Lp)) * 6.0 * 0.1 * A
    pose["rightFoot"][1] = REST["rightFoot"][2] + (-1.0 * 0.1 * 2.0) * A
    pose["rightFoot"][2] = REST["rightFoot"][3] + (-0.5 + cos(Lp)) * 0.1 * 0.025 * A

    # tail: xRot += (rad(-40) - cos(rad(-120)+Lp)) * 1.8 * 0.1 * A (901-944)
    #       z += cos(rad(-100)+Lp) * 0.1 * 0.03 * A (947-978)
    pose["tail"][3] = REST["tail"][4] + (rad(-40) - cos(rad(-120) + Lp)) * 1.8 * 0.1 * A
    pose["tail"][2] = REST["tail"][3] + cos(rad(-100) + Lp) * 0.1 * 0.03 * A

    return pose


def rot_x(a):
    c, s = math.cos(a), math.sin(a)
    return [[1, 0, 0], [0, c, -s], [0, s, c]]


def rot_y(a):
    c, s = math.cos(a), math.sin(a)
    return [[c, 0, s], [0, 1, 0], [-s, 0, c]]


def rot_z(a):
    c, s = math.cos(a), math.sin(a)
    return [[c, -s, 0], [s, c, 0], [0, 0, 1]]


def matmul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(len(b))) for j in range(len(b[0]))] for i in range(len(a))]


def world_transforms(pose):
    """World 4x4 (as 3x3 R and t in blocks) of each part: parent * T(p/16) * Rz * Ry * Rx.

    Written with explicit rotation matrices and the standard right-handed Rx, Ry, Rz. This is an
    independent route to the Java quaternion composition, and it uses the vanilla order Z, Y, X.
    """
    world = {}
    for n in ORDER:
        parent = REST[n][0]
        x, y, z, xr, yr, zr = pose[n]
        R_local = matmul(rot_z(zr), matmul(rot_y(yr), rot_x(xr)))
        t_local = [x / 16.0, y / 16.0, z / 16.0]
        if parent is None:
            R_w = R_local
            t_w = t_local
        else:
            Rp, tp = world[parent]
            R_w = matmul(Rp, R_local)
            t_w = [tp[i] + sum(Rp[i][k] * t_local[k] for k in range(3)) for i in range(3)]
        world[n] = (R_w, t_w)
    return world


def quat_to_R(qx, qy, qz, qw):
    return [
        [1 - 2 * (qy * qy + qz * qz), 2 * (qx * qy - qz * qw), 2 * (qx * qz + qy * qw)],
        [2 * (qx * qy + qz * qw), 1 - 2 * (qx * qx + qz * qz), 2 * (qy * qz - qx * qw)],
        [2 * (qx * qz - qy * qw), 2 * (qy * qz + qx * qw), 1 - 2 * (qx * qx + qy * qy)],
    ]


def read_csv(path):
    with open(path, newline="") as fh:
        return {row["name"]: row for row in csv.DictReader(fh)}


def compare_pose(rows, pose):
    """Max abs diff and count over tolerance, for x, y, z, xRot, yRot, zRot of every part."""
    fields = ["x", "y", "z", "xRot", "yRot", "zRot"]
    worst = 0.0
    bad = []
    for n in ORDER:
        if n not in rows:
            bad.append((n, "missing"))
            continue
        for i, f in enumerate(fields):
            if n == "root":
                continue
            got = float(rows[n][f])
            want = pose[n][i]
            d = abs(got - want)
            worst = max(worst, d)
            if d > TOL:
                bad.append((n, f, got, want, d))
    return worst, bad


def compare_world(rows, pose):
    worst = 0.0
    bad = []
    world = world_transforms(pose)
    for n in ORDER:
        R_w, t_w = world[n]
        r = rows[n]
        t_java = [float(r["tx"]), float(r["ty"]), float(r["tz"])]
        R_java = quat_to_R(float(r["qx"]), float(r["qy"]), float(r["qz"]), float(r["qw"]))
        for i in range(3):
            d = abs(t_java[i] - t_w[i])
            worst = max(worst, d)
            if d > TOL:
                bad.append((n, "t", i, t_java[i], t_w[i]))
            for j in range(3):
                d = abs(R_java[i][j] - R_w[i][j])
                worst = max(worst, d)
                if d > TOL:
                    bad.append((n, "R", i, j, R_java[i][j], R_w[i][j]))
    return worst, bad


def check_rest(rows):
    pose = {n: list(REST[n][1:]) for n in ORDER}
    return compare_pose(rows, pose)


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    csv_dir, cases_path = argv[1], argv[2]
    exact = "--exact-cos" in argv
    overall_ok = True

    rest_rows = read_csv(os.path.join(csv_dir, "poses-rest.csv"))
    worst, bad = check_rest(rest_rows)
    rest_ok = not bad
    overall_ok &= rest_ok
    print(f"rest pose vs createBodyLayer (bytecode): max abs diff {worst:.3e}, "
          f"over tol {len(bad)} -> {'PASS' if rest_ok else 'FAIL'}")
    for b in bad[:5]:
        print("   ", b)

    with open(cases_path) as fh:
        lines = [ln.rstrip("\n") for ln in fh if ln.strip() and not ln.startswith("#")]
    header = lines[0].split("\t")
    for line in lines[1:]:
        c = dict(zip(header, line.split("\t")))
        name = c["name"]
        L, A, Y, P = float(c["limbSwing"]), float(c["limbSwingAmount"]), float(c["netHeadYaw"]), float(c["headPitch"])
        baby = c["baby"] == "1"
        expect = c["expect"]
        rows = read_csv(os.path.join(csv_dir, f"poses-{name}.csv"))
        # The oracle always expects the case's own inputs. The harness may be run with a different
        # A (negative case); then the expected pose still uses the oracle's A.
        pose = expected_pose(L, A, Y, P, baby)
        worst_pose, bad_pose = compare_pose(rows, pose)
        worst_world, bad_world = compare_world(rows, pose)
        n_bad = len(bad_pose) + len(bad_world)
        if expect == "match":
            ok = n_bad == 0
        else:
            ok = n_bad > 0
        overall_ok &= ok
        print(f"case {name}: L={L} A={A} Y={Y} P={P} baby={int(baby)} expect={expect}")
        print(f"  pose fields: max abs diff {worst_pose:.3e}, over tol {len(bad_pose)} "
              f"(of {len(ORDER) * 6 - 6})")
        print(f"  world transform (explicit Rz*Ry*Rx, parent chain): max abs diff {worst_world:.3e}, "
              f"over tol {len(bad_world)}")
        for b in (bad_pose + bad_world)[:4]:
            print("    first deviations:", b)
        if exact:
            pose_exact = expected_pose(L, A, Y, P, baby, cos=math.cos)
            table_gap = max(abs(pose[n][i] - pose_exact[n][i]) for n in ORDER for i in range(6))
            print(f"  informational: table cos vs exact math.cos, max field gap {table_gap:.3e}")
        print(f"  -> {'PASS' if ok else 'FAIL'}")
    print("ORACLE: ALL CASES AS EXPECTED" if overall_ok else "ORACLE: UNEXPECTED RESULT")
    return 0 if overall_ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
