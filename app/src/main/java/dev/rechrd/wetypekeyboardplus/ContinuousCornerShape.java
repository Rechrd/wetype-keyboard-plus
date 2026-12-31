package dev.rechrd.wetypekeyboardplus;

import android.graphics.Path;

/**
 * Ported from Kyant0/Shapes (https://github.com/Kyant0/Shapes),
 * Copyright 2026 Kyant, Apache License 2.0.
 */
final class ContinuousCornerShape {
    private static final double SQRT_2 = 1.4142135623730951;
    private static final double FRAC_PI_4 = 0.7853981633974483;
    private static final double FRAC_1_SQRT_2 = 0.7071067811865476;
    private static final double EXTENDED_FRACTION = 2.0 / 3.0;
    private static final double ARC_FRACTION = 0.5;
    private static final float CORNER_RADIUS_SCALE = 0.94f;

    private static final CornerBuilder CORNERS = new CornerBuilder();
    private ContinuousCornerShape() {}

    static Path build(Path path, float width, float height, float radius) {
        if (path == null) {
            path = new Path();
        }
        path.rewind();
        if (width <= 0f || height <= 0f) {
            return path;
        }
        float maxRadius = Math.min(width, height) * 0.5f;
        float r = Math.max(0f, Math.min(radius, maxRadius));
        if (r <= 0f) {
            path.addRect(0f, 0f, width, height, Path.Direction.CW);
            return path;
        }
        if (!ModuleSettings.current().smoothCorners() || (width == height && r >= maxRadius)) {
            path.addRoundRect(0f, 0f, width, height, r, r, Path.Direction.CW);
            return path;
        }

        double w = width;
        double h = height;
        double radiusPx = r * CORNER_RADIUS_SCALE;
        double tW = clamp((width * 0.5 - radiusPx) / radiusPx, 0.0, 1.0);
        double tH = clamp((height * 0.5 - radiusPx) / radiusPx, 0.0, 1.0);
        double[] p = CORNERS.points(tW, tH);
        if (p.length < 20) {
            return path;
        }

        double x = w - radiusPx;
        double y = 0.0;
        path.moveTo((float) (x + p[0] * radiusPx), (float) (y + p[1] * radiusPx));
        path.cubicTo(
                (float) (x + p[2] * radiusPx), (float) (y + p[3] * radiusPx),
                (float) (x + p[4] * radiusPx), (float) (y + p[5] * radiusPx),
                (float) (x + p[6] * radiusPx), (float) (y + p[7] * radiusPx));
        path.cubicTo(
                (float) (x + p[8] * radiusPx), (float) (y + p[9] * radiusPx),
                (float) (x + p[10] * radiusPx), (float) (y + p[11] * radiusPx),
                (float) (x + p[12] * radiusPx), (float) (y + p[13] * radiusPx));
        path.cubicTo(
                (float) (x + p[14] * radiusPx), (float) (y + p[15] * radiusPx),
                (float) (x + p[16] * radiusPx), (float) (y + p[17] * radiusPx),
                (float) (x + p[18] * radiusPx), (float) (y + p[19] * radiusPx));

        x = w - radiusPx;
        y = h;
        path.lineTo((float) (x + p[18] * radiusPx), (float) (y - p[19] * radiusPx));
        path.cubicTo(
                (float) (x + p[16] * radiusPx), (float) (y - p[17] * radiusPx),
                (float) (x + p[14] * radiusPx), (float) (y - p[15] * radiusPx),
                (float) (x + p[12] * radiusPx), (float) (y - p[13] * radiusPx));
        path.cubicTo(
                (float) (x + p[10] * radiusPx), (float) (y - p[11] * radiusPx),
                (float) (x + p[8] * radiusPx), (float) (y - p[9] * radiusPx),
                (float) (x + p[6] * radiusPx), (float) (y - p[7] * radiusPx));
        path.cubicTo(
                (float) (x + p[4] * radiusPx), (float) (y - p[5] * radiusPx),
                (float) (x + p[2] * radiusPx), (float) (y - p[3] * radiusPx),
                (float) (x + p[0] * radiusPx), (float) (y - p[1] * radiusPx));

        x = radiusPx;
        y = h;
        path.lineTo((float) (x - p[0] * radiusPx), (float) (y - p[1] * radiusPx));
        path.cubicTo(
                (float) (x - p[2] * radiusPx), (float) (y - p[3] * radiusPx),
                (float) (x - p[4] * radiusPx), (float) (y - p[5] * radiusPx),
                (float) (x - p[6] * radiusPx), (float) (y - p[7] * radiusPx));
        path.cubicTo(
                (float) (x - p[8] * radiusPx), (float) (y - p[9] * radiusPx),
                (float) (x - p[10] * radiusPx), (float) (y - p[11] * radiusPx),
                (float) (x - p[12] * radiusPx), (float) (y - p[13] * radiusPx));
        path.cubicTo(
                (float) (x - p[14] * radiusPx), (float) (y - p[15] * radiusPx),
                (float) (x - p[16] * radiusPx), (float) (y - p[17] * radiusPx),
                (float) (x - p[18] * radiusPx), (float) (y - p[19] * radiusPx));

        x = radiusPx;
        y = 0.0;
        path.lineTo((float) (x - p[18] * radiusPx), (float) (y + p[19] * radiusPx));
        path.cubicTo(
                (float) (x - p[16] * radiusPx), (float) (y + p[17] * radiusPx),
                (float) (x - p[14] * radiusPx), (float) (y + p[15] * radiusPx),
                (float) (x - p[12] * radiusPx), (float) (y + p[13] * radiusPx));
        path.cubicTo(
                (float) (x - p[10] * radiusPx), (float) (y + p[11] * radiusPx),
                (float) (x - p[8] * radiusPx), (float) (y + p[9] * radiusPx),
                (float) (x - p[6] * radiusPx), (float) (y + p[7] * radiusPx));
        path.cubicTo(
                (float) (x - p[4] * radiusPx), (float) (y + p[5] * radiusPx),
                (float) (x - p[2] * radiusPx), (float) (y + p[3] * radiusPx),
                (float) (x - p[0] * radiusPx), (float) (y + p[1] * radiusPx));
        path.close();
        return path;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class CornerBuilder {
        private final double theta;
        private final double cos;
        private final double sin;
        private final double cot;
        private final double cos2;
        private final double sin2;
        private final double cos3;
        private final double sin3;
        private final double k0;
        private final double k1;
        private final double k2;
        private final double k3;
        private final double[][][] cache;

        CornerBuilder() {
            theta = (1.0 - ARC_FRACTION) * FRAC_PI_4;
            cos = Math.cos(theta);
            sin = Math.sin(theta);
            cot = 1.0 / Math.tan(theta);
            cos2 = cos * cos;
            sin2 = sin * sin;
            cos3 = cos2 * cos;
            sin3 = sin2 * sin;

            k0 = 27.0 * (SQRT_2 - 6.0 * cos + 6.0 * SQRT_2 * cos2 - 4.0 * cos3) * cot
                    + 2.0 * sin * (-9.0 + 2.0 * (SQRT_2 - 2.0 * sin) * sin3
                    + 2.0 * SQRT_2 * cos * (9.0 + sin2)
                    - 2.0 * cos2 * (9.0 + 2.0 * sin2));
            k1 = -81.0 * (-2.0 + SQRT_2 + 4.0 * (-1.0 + SQRT_2) * cos
                    + 2.0 * (-2.0 + SQRT_2) * cos2) * cot
                    - 4.0 * sin * (-9.0 + 9.0 * SQRT_2 + SQRT_2 * sin3
                    + (-2.0 + SQRT_2) * cos * (9.0 + sin2));
            k2 = 9.0 * (9.0 * (-4.0 + 3.0 * SQRT_2
                    + (-6.0 + 4.0 * SQRT_2) * cos) * cot
                    + (-6.0 + 4.0 * SQRT_2) * sin);
            k3 = 27.0 * (10.0 - 7.0 * SQRT_2) * cot;

            cache = new double[][][]{
                    {buildEven(0.0), buildUneven(0.0, 1.0)},
                    {buildUneven(1.0, 0.0), buildEven(1.0)}
            };
        }

        double[] points(double tH, double tV) {
            int i;
            if (tH == 0.0) {
                i = 0;
            } else if (tH == 1.0) {
                i = 1;
            } else {
                return build(tH, tV);
            }
            int j;
            if (tV == 0.0) {
                j = 0;
            } else if (tV == 1.0) {
                j = 1;
            } else {
                return build(tH, tV);
            }
            return cache[i][j];
        }

        private double[] build(double tH, double tV) {
            return tH == tV ? buildEven(tH) : buildUneven(tH, tV);
        }

        private double[] buildEven(double t) {
            double k = EXTENDED_FRACTION * t;
            double kappa = solveCubicSingle(k3, k2, k1 + 8.0 * (-k) * sin3 * sin, k0);

            double x3 = FRAC_1_SQRT_2 + (-FRAC_1_SQRT_2 + sin) / kappa;
            double y3 = 1.0 - FRAC_1_SQRT_2 + (FRAC_1_SQRT_2 - cos) / kappa;
            double x2 = x3 - y3 * cot;
            double x1 = x2 - 1.5 * kappa * y3 * y3 / sin3;
            double x0 = -k;

            double x6 = 1.0 - y3;
            double y6 = 1.0 - x3;
            double y7 = 1.0 - x2;
            double y8 = 1.0 - x1;
            double y9 = 1.0 - x0;

            double a = 1.5 * kappa;
            double g = cos2 - sin2;
            double x36 = x6 - x3;
            double y36 = y6 - y3;
            double c = -(cos * y36 - sin * x36);
            double lambda = (-g + Math.sqrt(g * g - 4.0 * a * c)) / (2.0 * a);
            double x4 = x3 + lambda * cos;
            double y4 = y3 + lambda * sin;
            double x5 = x6 - lambda * sin;
            double y5 = y6 - lambda * cos;

            return new double[]{x0, 0.0, x1, 0.0, x2, 0.0, x3, y3, x4, y4, x5, y5,
                    x6, y6, 1.0, y7, 1.0, y8, 1.0, y9};
        }

        private double[] buildUneven(double tH, double tV) {
            double kH = EXTENDED_FRACTION * tH;
            double kV = EXTENDED_FRACTION * tV;

            double kappa3 = solveCubicSingle(k3, k2, k1 + 8.0 * (-kH) * sin3 * sin, k0);
            double kappa6 = solveCubicSingle(k3, k2, k1 + 8.0 * (-kV) * sin3 * sin, k0);

            double x3 = FRAC_1_SQRT_2 + (-FRAC_1_SQRT_2 + sin) / kappa3;
            double y3 = 1.0 - FRAC_1_SQRT_2 + (FRAC_1_SQRT_2 - cos) / kappa3;
            double x2 = x3 - y3 * cot;
            double x1 = x2 - 1.5 * kappa3 * y3 * y3 / sin3;
            double x0 = -kH;

            double x3p = FRAC_1_SQRT_2 + (-FRAC_1_SQRT_2 + sin) / kappa6;
            double y3p = 1.0 - FRAC_1_SQRT_2 + (FRAC_1_SQRT_2 - cos) / kappa6;
            double x2p = x3p - y3p * cot;
            double x1p = x2p - 1.5 * kappa6 * y3p * y3p / sin3;
            double x0p = -kV;
            double x6 = 1.0 - y3p;
            double y6 = 1.0 - x3p;
            double y7 = 1.0 - x2p;
            double y8 = 1.0 - x1p;
            double y9 = 1.0 - x0p;

            double a = 1.5 * kappa3;
            double b = 1.5 * kappa6;
            double g = cos2 - sin2;
            double x36 = x6 - x3;
            double y36 = y6 - y3;
            double c = -(cos * y36 - sin * x36);
            double d = sin * y36 - cos * x36;
            double p = 2.0 * (d / b);
            double q = g * g * g / (a * b * b);
            double r = (a * d * d + c * g * g) / (a * b * b);
            double lambda6 = solveDepressedQuarticSingle(p, q, r);
            double lambda3 = (-d - b * lambda6 * lambda6) / g;
            double x4 = x3 + lambda3 * cos;
            double y4 = y3 + lambda3 * sin;
            double x5 = x6 - lambda6 * sin;
            double y5 = y6 - lambda6 * cos;

            return new double[]{x0, 0.0, x1, 0.0, x2, 0.0, x3, y3, x4, y4, x5, y5,
                    x6, y6, 1.0, y7, 1.0, y8, 1.0, y9};
        }

        private static double solveCubicSingle(double a, double b, double c, double d) {
            double f = ((3.0 * c / a) - (b * b) / (a * a)) / 3.0;
            double g = ((2.0 * b * b * b) / (a * a * a)
                    - (9.0 * b * c) / (a * a) + (27.0 * d) / a) / 27.0;
            double h = g * g / 4.0 + f * f * f / 27.0;
            double sqrtH = Math.sqrt(h);
            return Math.cbrt(-g / 2.0 + sqrtH) + Math.cbrt(-g / 2.0 - sqrtH) - b / (3.0 * a);
        }

        private static double solveDepressedQuarticSingle(double p, double q, double r) {
            double b = -p / 2.0;
            double c = -r;
            double d = r * p / 2.0 - q * q / 8.0;
            double f = ((3.0 * c) - (b * b)) / 3.0;
            double g = ((2.0 * b * b * b) - (9.0 * b * c) + (27.0 * d)) / 27.0;
            double radius = Math.sqrt(-f * f * f / 27.0);
            double phi = Math.acos(-g / (2.0 * radius));
            double y = 2.0 * Math.sqrt(-f / 3.0) * Math.cos(phi / 3.0);
            double z = y - b / 3.0;
            double u = Math.sqrt(2.0 * z - p);
            return (u - Math.sqrt(u * u - 4.0 * (z + q / (2.0 * u)))) / 2.0;
        }
    }
}
