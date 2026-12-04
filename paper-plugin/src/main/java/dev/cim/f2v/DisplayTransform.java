package dev.cim.f2v;

/**
 * Pure math for one captured draw: a block-space pose matrix M (the PoseStack at the moment of the draw, applied to
 * model points p in block units, origin at the block corner) becomes a display transformation D on an item model
 * drawn centred on the block centre.
 *
 * <p>Centring. An item model point m (16 units per block) is at block-space p = m / 16 and centred display space
 * c = p - 0.5. The world offset from the block centre is M(p) - 0.5. With M(p) = A p + b this is D(c) = A c + t,
 * where t = A (0.5, 0.5, 0.5) + b - (0.5, 0.5, 0.5).
 *
 * <p>Decomposition. Vanilla {@code Transformation} is translation, then left rotation, scale, right rotation:
 * D(c) = t + L (S (R c)). Any invertible linear map has an SVD A = U Sigma V^T with U and V rotations, so
 * L = U, S = Sigma, R = V^T represent every A with a positive determinant exactly. A negative determinant (a mirror)
 * is carried by a negative scale on one axis, with U made a rotation; this is reported as {@code mirrored}. Nothing is
 * approximated, and shear is not a case: a sheared matrix still has an SVD.
 */
public final class DisplayTransform {

    /** Translation, left rotation (x, y, z, w), scale, right rotation (x, y, z, w), and whether a mirror was carried. */
    public record Transform(double[] translation, double[] leftRotation, double[] scale, double[] rightRotation,
                            boolean mirrored) {
    }

    private DisplayTransform() {
    }

    /** The display transform of a 4x4 block-space pose given as 16 floats, JOML column-major (m[col*4 + row]). */
    public static Transform fromPose(float[] m) {
        double[][] a = new double[3][3];
        double[] b = new double[3];
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                a[row][col] = m[col * 4 + row];
            }
            b[row] = m[12 + row];
        }
        return fromAffine(a, b);
    }

    /** The display transform of M(p) = A p + b in block units, centred as in the class comment. */
    public static Transform fromAffine(double[][] a, double[] b) {
        double[] t = new double[3];
        for (int r = 0; r < 3; r++) {
            t[r] = (a[r][0] + a[r][1] + a[r][2]) * 0.5 + b[r] - 0.5;
        }
        return decompose(a, t);
    }

    /** SVD-based decomposition of the linear part; {@code t} is the display translation. */
    public static Transform decompose(double[][] a, double[] t) {
        double det = det3(a);
        // eigen-decomposition of A^T A
        double[][] ata = mul(transpose(a), a);
        double[][] v = eigenSym(ata);
        if (det3(v) < 0) {
            for (int r = 0; r < 3; r++) {
                v[r][2] = -v[r][2];
            }
        }
        double[] sigma = new double[3];
        double[][] u = new double[3][3];
        for (int c = 0; c < 3; c++) {
            double lambda = ata(ata, v, c);
            sigma[c] = Math.sqrt(Math.max(lambda, 0));
            if (sigma[c] < 1e-12) {
                throw new IllegalArgumentException("singular linear part: " + det);
            }
            for (int r = 0; r < 3; r++) {
                double s = 0;
                for (int k = 0; k < 3; k++) {
                    s += a[r][k] * v[k][c];
                }
                u[r][c] = s / sigma[c];
            }
        }
        boolean mirrored = det < 0;
        if (mirrored) {
            // det(U) is -1 when det(A) < 0: move the reflection onto the scale of the third axis
            for (int r = 0; r < 3; r++) {
                u[r][2] = -u[r][2];
            }
            sigma[2] = -sigma[2];
        }
        double[] left = quatOf(u);
        double[] right = quatOf(transpose(v));
        return new Transform(t.clone(), left, sigma, right, mirrored);
    }

    /** Rebuilds the linear part L S R from a transform, for the checks. */
    public static double[][] linearOf(Transform tr) {
        double[][] l = matOf(tr.leftRotation());
        double[][] r = matOf(tr.rightRotation());
        double[][] s = new double[3][3];
        for (int i = 0; i < 3; i++) {
            s[i][i] = tr.scale()[i];
        }
        return mul(mul(l, s), r);
    }

    /** Applies D to a centred display point c: t + L (S (R c)). */
    public static double[] apply(Transform tr, double[] c) {
        double[][] lin = linearOf(tr);
        double[] out = new double[3];
        for (int r = 0; r < 3; r++) {
            out[r] = tr.translation()[r];
            for (int k = 0; k < 3; k++) {
                out[r] += lin[r][k] * c[k];
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ small linear algebra

    static double det3(double[][] m) {
        return m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
                - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
    }

    static double[][] transpose(double[][] m) {
        double[][] t = new double[3][3];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                t[c][r] = m[r][c];
            }
        }
        return t;
    }

    /** Matrix times column vector. */
    static double[] mv(double[][] a, double[] x) {
        double[] out = new double[3];
        for (int r = 0; r < 3; r++) {
            for (int k = 0; k < 3; k++) {
                out[r] += a[r][k] * x[k];
            }
        }
        return out;
    }

    static double[][] mul(double[][] a, double[][] b) {
        double[][] out = new double[3][3];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                double s = 0;
                for (int k = 0; k < 3; k++) {
                    s += a[r][k] * b[k][c];
                }
                out[r][c] = s;
            }
        }
        return out;
    }

    /** v^T a v for column v of the matrix {@code basis}. */
    private static double ata(double[][] a, double[][] basis, int col) {
        double[] x = {basis[0][col], basis[1][col], basis[2][col]};
        double s = 0;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                s += x[r] * a[r][c] * x[c];
            }
        }
        return s;
    }

    /** Cyclic Jacobi on a symmetric 3x3: returns the orthogonal matrix of eigenvectors (columns). */
    static double[][] eigenSym(double[][] symmetric) {
        double[][] a = new double[3][3];
        for (int r = 0; r < 3; r++) {
            a[r] = symmetric[r].clone();
        }
        double[][] v = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        for (int sweep = 0; sweep < 60; sweep++) {
            double off = Math.abs(a[0][1]) + Math.abs(a[0][2]) + Math.abs(a[1][2]);
            if (off < 1e-300) {
                break;
            }
            for (int p = 0; p < 2; p++) {
                for (int q = p + 1; q < 3; q++) {
                    if (Math.abs(a[p][q]) < 1e-300) {
                        continue;
                    }
                    double theta = (a[q][q] - a[p][p]) / (2 * a[p][q]);
                    double t = Math.signum(theta) / (Math.abs(theta) + Math.sqrt(theta * theta + 1));
                    if (theta == 0) {
                        t = 1;
                    }
                    double c = 1 / Math.sqrt(t * t + 1);
                    double s = t * c;
                    double[][] j = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
                    j[p][p] = c;
                    j[q][q] = c;
                    j[p][q] = s;
                    j[q][p] = -s;
                    a = mul(mul(transpose(j), a), j);
                    v = mul(v, j);
                }
            }
        }
        return v;
    }

    /** Quaternion (x, y, z, w) of a rotation matrix (Shepperd's method). */
    static double[] quatOf(double[][] r) {
        double trace = r[0][0] + r[1][1] + r[2][2];
        double x, y, z, w;
        if (trace > 0) {
            double s = Math.sqrt(trace + 1) * 2;
            w = 0.25 * s;
            x = (r[2][1] - r[1][2]) / s;
            y = (r[0][2] - r[2][0]) / s;
            z = (r[1][0] - r[0][1]) / s;
        } else if (r[0][0] > r[1][1] && r[0][0] > r[2][2]) {
            double s = Math.sqrt(1 + r[0][0] - r[1][1] - r[2][2]) * 2;
            w = (r[2][1] - r[1][2]) / s;
            x = 0.25 * s;
            y = (r[0][1] + r[1][0]) / s;
            z = (r[0][2] + r[2][0]) / s;
        } else if (r[1][1] > r[2][2]) {
            double s = Math.sqrt(1 + r[1][1] - r[0][0] - r[2][2]) * 2;
            w = (r[0][2] - r[2][0]) / s;
            x = (r[0][1] + r[1][0]) / s;
            y = 0.25 * s;
            z = (r[1][2] + r[2][1]) / s;
        } else {
            double s = Math.sqrt(1 + r[2][2] - r[0][0] - r[1][1]) * 2;
            w = (r[1][0] - r[0][1]) / s;
            x = (r[0][2] + r[2][0]) / s;
            y = (r[1][2] + r[2][1]) / s;
            z = 0.25 * s;
        }
        return new double[] {x, y, z, w};
    }

    /** The rotation matrix of a quaternion (x, y, z, w). */
    static double[][] matOf(double[] q) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        return new double[][] {
            {1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)},
            {2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)},
            {2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)}
        };
    }
}
