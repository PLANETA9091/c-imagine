package dev.cim.f2v;

import java.util.List;

/**
 * Selftest for the structure path: {@link DisplayTransform} (exact decomposition of random and rotated matrices, a
 * mirror, a singular input) and {@link DrawPack} (exact conversion of a rotated draw, pose grouping, and the checks
 * with two negative controls: a perturbed pose must fail the transform check, a shifted sprite rectangle must fail
 * the element check). Pure: no server, no client.
 */
public final class DrawPackSelftest {

    private DrawPackSelftest() {
    }

    private static int bad;
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            bad++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) {
        decomposition();
        draws();
        System.out.println(bad == 0
                ? "DrawPackSelftest: ALL PASS (" + checks + " checks)"
                : "DrawPackSelftest: " + bad + " of " + checks + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    /** A deterministic pseudo-random number in [-1, 1). */
    private static double rnd(long[] state) {
        state[0] = state[0] * 6364136223846793005L + 1442695040888963407L;
        return ((state[0] >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    static void decomposition() {
        long[] st = {12345L};
        for (int trial = 0; trial < 200; trial++) {
            double[][] a = new double[3][3];
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    a[r][c] = rnd(st) * 2;
                }
            }
            double[] b = {rnd(st), rnd(st), rnd(st)};
            if (Math.abs(DisplayTransform.det3(a)) < 1e-3) {
                continue;
            }
            DisplayTransform.Transform tr = DisplayTransform.fromAffine(a, b);
            double[][] lin = DisplayTransform.linearOf(tr);
            boolean linOk = true;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    linOk &= Math.abs(lin[r][c] - a[r][c]) < 1e-9;
                }
            }
            check(linOk, "trial " + trial + ": L S R equals A");
            check(tr.mirrored() == (DisplayTransform.det3(a) < 0), "trial " + trial + ": mirrored iff det < 0");
            // D(c) = A c + t, with t = A (0.5,0.5,0.5) + b - 0.5, for a random centred point
            double[] c = {rnd(st), rnd(st), rnd(st)};
            double[] got = DisplayTransform.apply(tr, c);
            boolean ptOk = true;
            for (int r = 0; r < 3; r++) {
                double want = b[r] - 0.5 + 0.5 * (a[r][0] + a[r][1] + a[r][2]);
                for (int k = 0; k < 3; k++) {
                    want += a[r][k] * c[k];
                }
                ptOk &= Math.abs(got[r] - want) < 1e-9;
            }
            check(ptOk, "trial " + trial + ": apply matches A c + t");
            double sl = Math.hypot(tr.leftRotation()[0], Math.hypot(tr.leftRotation()[1],
                    Math.hypot(tr.leftRotation()[2], tr.leftRotation()[3])));
            check(Math.abs(sl - 1) < 1e-9, "trial " + trial + ": left quaternion is a unit quaternion");
        }
        // identity and a pure translation
        DisplayTransform.Transform id = DisplayTransform.fromAffine(new double[][] {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}},
                new double[] {0, 0, 0});
        check(id.translation()[0] == 0 && id.translation()[1] == 0 && id.translation()[2] == 0, "identity translation 0");
        for (double s : id.scale()) {
            check(Math.abs(s - 1) < 1e-12, "identity scale 1");
        }
        DisplayTransform.Transform tr = DisplayTransform.fromAffine(new double[][] {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}},
                new double[] {0.25, 0, 0});
        check(Math.abs(tr.translation()[0] - 0.25) < 1e-12, "pure translation b moves the display by b");
        // singular input is refused
        boolean threw = false;
        try {
            DisplayTransform.fromAffine(new double[][] {{1, 0, 0}, {0, 0, 0}, {0, 0, 1}}, new double[3]);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        check(threw, "singular linear part throws");
    }

    /** A pose: rotation of {@code angle} about Y plus translation b, JOML column-major 16 floats. */
    static float[] rotY(double angle, double[] b, double scaleX) {
        double c = Math.cos(angle), s = Math.sin(angle);
        float[] m = new float[16];
        m[0] = (float) (c * scaleX);
        m[1] = 0;
        m[2] = (float) -s;
        m[4] = 0;
        m[5] = 1;
        m[6] = 0;
        m[8] = (float) s;
        m[9] = 0;
        m[10] = (float) c;
        m[12] = (float) b[0];
        m[13] = (float) b[1];
        m[14] = (float) b[2];
        m[15] = 1;
        return m;
    }

    /** A draw of the reference face: plane x = 0.25, y in [0.25, 0.75], z in [0.125, 0.5], UV the sprite's full face. */
    static DrawPack.Draw referenceDraw(float[] pose, double[] rect) {
        double[][] pos = new double[4][3];
        double[][] uv = new double[4][2];
        double[][] yz = {{0.25, 0.125}, {0.75, 0.125}, {0.75, 0.5}, {0.25, 0.5}};
        for (int i = 0; i < 4; i++) {
            pos[i][0] = 0.25;
            pos[i][1] = yz[i][0];
            pos[i][2] = yz[i][1];
            // the sprite's full face, mapped affinely: u along z, v along y
            double tu = (yz[i][1] - 0.125) / 0.375;
            double tv = (yz[i][0] - 0.25) / 0.5;
            uv[i][0] = rect[0] + (rect[2] - rect[0]) * tu;
            uv[i][1] = rect[1] + (rect[3] - rect[1]) * tv;
        }
        return new DrawPack.Draw("test:block/a", rect, pose, pos, uv);
    }

    static void draws() {
        double[] rect = {0.25, 0.5, 0.2578125, 0.5078125};
        double[] b = {0.3, 0.1, 0.2};
        float[] pose = rotY(Math.toRadians(30), b, 1);
        DrawPack.Draw d = referenceDraw(pose, rect);
        DrawPack.Quad q = DrawPack.convertDraw(d);
        check(q.outcome() == CatalogPack.Outcome.EXACT, "rotated draw of an axis rectangle is EXACT, got " + q.outcome());
        DrawPack.Result r = DrawPack.convert("test:entity", List.of(d), 0);
        check(r.groups().size() == 1, "one pose, one group");
        check(r.reexpanded() == 1 && r.reexpandFailed() == 0, "element re-expands from its JSON");
        check(r.transformChecked() == 1 && r.transformFailed() == 0, "display transform reproduces M(p) - 0.5");
        check(!r.mirrored(), "rotation is not a mirror");

        // negative control: a display transform of a different pose must fail the transform check against the
        // captured pose (the check compares the transform with the captured M(p), so the transform is what is tested)
        float[] wrong = rotY(Math.toRadians(31), b, 1);
        DrawPack.Quad qq = DrawPack.convertDraw(d);
        int[] wrongCheck = DrawPack.checkElement(qq.element() == null ? null
                : CatalogPack.model(List.of(qq.element())).getAsJsonArray("elements").get(0).getAsJsonObject(),
                qq, DisplayTransform.fromPose(wrong));
        check(wrongCheck[3] == 1, "negative control: a transform of a 31 degree pose fails the check on a 30 degree draw");
        int[] rightCheck = DrawPack.checkElement(CatalogPack.model(List.of(qq.element())).getAsJsonArray("elements")
                .get(0).getAsJsonObject(), qq, DisplayTransform.fromPose(pose));
        check(rightCheck[3] == 0 && rightCheck[0] == 1, "the transform of the captured pose passes the check");

        // negative control: a claimed sprite rectangle that does not contain the captured UV leaves the sprite.
        // (The element check cannot catch a wrong rectangle by itself: it uses the same frame. The rectangle is
        // taken from the client and is not checked against the atlas; see the design doc.)
        double[] shifted = {0.2539062, 0.5, 0.2617187, 0.5078125};
        DrawPack.Draw claimed = new DrawPack.Draw("test:block/a", shifted, pose, d.pos(), d.uv());
        check(DrawPack.convertDraw(claimed).outcome() == CatalogPack.Outcome.UV_OUTSIDE_SPRITE,
                "negative control: UV outside the claimed sprite is flagged UV_OUTSIDE_SPRITE");

        // grouping: two draws with the same pose share a group; a third pose starts another
        float[] other = rotY(Math.toRadians(-40), new double[] {0.5, 0.5, 0.5}, 1);
        DrawPack.Result rg = DrawPack.convert("test:entity",
                List.of(d, referenceDraw(pose, rect), referenceDraw(other, rect)), 0);
        check(rg.groups().size() == 2, "two distinct poses make two groups, got " + rg.groups().size());
        check(rg.groups().get(0).quads().size() == 2, "same pose: two quads in the first group");

        // a mirror (scale x by -1): converted, flagged, and the transform still reproduces the pose
        float[] mirror = rotY(Math.toRadians(10), b, -1);
        DrawPack.Result rm = DrawPack.convert("test:entity", List.of(referenceDraw(mirror, rect)), 0);
        check(rm.mirrored(), "negative scale is flagged as a mirror");
        check(rm.transformFailed() == 0 && rm.converted() == 1, "mirror converts and reproduces the pose");

        // a rotated quad (not an axis rectangle in the model) is not converted, with its reason
        double[][] tilt = {{0.25, 0.25, 0.125}, {0.25, 0.75, 0.2}, {0.25, 0.75, 0.5}, {0.25, 0.25, 0.45}};
        DrawPack.Draw t = new DrawPack.Draw("test:block/a", rect, pose, tilt, d.uv());
        check(DrawPack.convertDraw(t).outcome() == CatalogPack.Outcome.NOT_RECTANGLE,
                "a skewed quad in the plane is NOT_RECTANGLE");
    }
}
