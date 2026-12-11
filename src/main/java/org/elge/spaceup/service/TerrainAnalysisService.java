package org.elge.spaceup.service;

import org.elge.spaceup.core.TopographicSpatialIndex;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Topographic terrain analysis service:
 * - TIN surface statistics (2D/3D areas, elevations, weighted slopes)
 * - Exact analytical Cut/Fill (Déblai/Remblai) earthwork volumes against a reference elevation
 * - Balanced elevation solver (Déblai == Remblai)
 */
public class TerrainAnalysisService {

    public record TerrainStats(
            int pointCount,
            int triangleCount,
            double minZ,
            double maxZ,
            double weightedMeanZ,
            double totalArea2D,
            double totalArea3D,
            double minSlopePct,
            double maxSlopePct,
            double weightedMeanSlopePct,
            double areaSlope0To5,
            double areaSlope5To15,
            double areaSlope15To30,
            double areaSlopeAbove30
    ) {}

    public record EarthworkResult(
            double referenceZ,
            double cutVolumeM3,
            double fillVolumeM3,
            double netVolumeM3,
            double cutAreaM2,
            double fillAreaM2,
            double neutralAreaM2,
            double balancedZ
    ) {}

    public record PolygonMetrics(
            double area2DM2,
            double perimeter2DM,
            double perimeter3DM
    ) {}

    public record SurfaceComparisonResult(
            double overlapAreaM2,
            double cutVolumeM3,
            double fillVolumeM3,
            double netVolumeM3,
            double cutAreaM2,
            double fillAreaM2,
            double neutralAreaM2,
            double minDeltaZ,
            double maxDeltaZ,
            double meanDeltaZ,
            Map<Triangle, Double> triangleMeanDeltaZ
    ) {}

    /**
     * Computes exact 2D area (Shoelace formula) and 2D/3D closed perimeter of a polygon.
     */
    public static PolygonMetrics computePolygonMetrics(List<Point> vertices) {
        if (vertices == null || vertices.size() < 3) {
            return new PolygonMetrics(0, 0, 0);
        }
        double shoelace = 0.0;
        double perim2D = 0.0;
        double perim3D = 0.0;
        int n = vertices.size();
        for (int i = 0; i < n; i++) {
            Point curr = vertices.get(i);
            Point next = vertices.get((i + 1) % n);
            shoelace += curr.getX() * next.getY() - next.getX() * curr.getY();
            double dx = next.getX() - curr.getX();
            double dy = next.getY() - curr.getY();
            double dz = next.getZ() - curr.getZ();
            perim2D += Math.hypot(dx, dy);
            perim3D += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return new PolygonMetrics(Math.abs(shoelace) / 2.0, perim2D, perim3D);
    }

    /**
     * Computes 2D horizontal area of a triangle.
     */
    public static double area2D(Point p1, Point p2, Point p3) {
        return Math.abs(
                (p1.getX() * (p2.getY() - p3.getY())
               + p2.getX() * (p3.getY() - p1.getY())
               + p3.getX() * (p1.getY() - p2.getY())) / 2.0
        );
    }

    /**
     * Computes 3D surface area of a triangle.
     */
    public static double area3D(Point p1, Point p2, Point p3) {
        double v1x = p2.getX() - p1.getX(), v1y = p2.getY() - p1.getY(), v1z = p2.getZ() - p1.getZ();
        double v2x = p3.getX() - p1.getX(), v2y = p3.getY() - p1.getY(), v2z = p3.getZ() - p1.getZ();
        double nx = v1y * v2z - v1z * v2y;
        double ny = v1z * v2x - v1x * v2z;
        double nz = v1x * v2y - v1y * v2x;
        return Math.sqrt(nx * nx + ny * ny + nz * nz) / 2.0;
    }

    /**
     * Computes triangle slope in percent (%). Returns 0 for horizontal or vertical degenerate triangles.
     */
    public static double slopePercent(Triangle t) {
        if (t == null) return 0.0;
        Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
        double v1x = p2.getX() - p1.getX(), v1y = p2.getY() - p1.getY(), v1z = p2.getZ() - p1.getZ();
        double v2x = p3.getX() - p1.getX(), v2y = p3.getY() - p1.getY(), v2z = p3.getZ() - p1.getZ();
        double nx = v1y * v2z - v1z * v2y;
        double ny = v1z * v2x - v1x * v2z;
        double nz = v1x * v2y - v1y * v2x;
        if (Math.abs(nz) < 1e-12) return 0.0;
        return (Math.sqrt(nx * nx + ny * ny) / Math.abs(nz)) * 100.0;
    }

    /**
     * Returns a standard hex color representing terrain slope class (%).
     */
    public static String slopeColorHex(double slopePct) {
        if (slopePct < 5.0) return "#2ecc71";   // Douce (< 5%)
        if (slopePct < 15.0) return "#f1c40f";  // Modérée (5% - 15%)
        if (slopePct < 30.0) return "#e67e22";  // Forte (15% - 30%)
        return "#e74c3c";                       // Escarpée (> 30%)
    }

    /**
     * Computes global terrain statistics across points and TIN triangles.
     */
    public TerrainStats computeStats(List<Point> points, List<Triangle> triangles) {
        int ptCount = points != null ? points.size() : 0;
        int triCount = triangles != null ? triangles.size() : 0;

        double minZ = Double.POSITIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        if (points != null) {
            for (Point p : points) {
                minZ = Math.min(minZ, p.getZ());
                maxZ = Math.max(maxZ, p.getZ());
            }
        }
        if (!Double.isFinite(minZ)) {
            minZ = 0.0;
            maxZ = 0.0;
        }

        double totalArea2D = 0.0;
        double totalArea3D = 0.0;
        double weightedZSum = 0.0;
        double weightedSlopeSum = 0.0;
        double minSlope = Double.POSITIVE_INFINITY;
        double maxSlope = Double.NEGATIVE_INFINITY;
        double s0To5 = 0.0, s5To15 = 0.0, s15To30 = 0.0, sAbove30 = 0.0;

        if (triangles != null) {
            for (Triangle t : triangles) {
                double a2 = area2D(t.getP1(), t.getP2(), t.getP3());
                double a3 = area3D(t.getP1(), t.getP2(), t.getP3());
                double avgZ = (t.getP1().getZ() + t.getP2().getZ() + t.getP3().getZ()) / 3.0;
                double slope = slopePercent(t);

                totalArea2D += a2;
                totalArea3D += a3;
                weightedZSum += a2 * avgZ;
                weightedSlopeSum += a2 * slope;
                minSlope = Math.min(minSlope, slope);
                maxSlope = Math.max(maxSlope, slope);

                if (slope < 5.0) s0To5 += a2;
                else if (slope < 15.0) s5To15 += a2;
                else if (slope < 30.0) s15To30 += a2;
                else sAbove30 += a2;
            }
        }

        if (!Double.isFinite(minSlope)) {
            minSlope = 0.0;
            maxSlope = 0.0;
        }
        double meanZ = totalArea2D > 1e-12 ? weightedZSum / totalArea2D : (minZ + maxZ) / 2.0;
        double meanSlope = totalArea2D > 1e-12 ? weightedSlopeSum / totalArea2D : 0.0;

        return new TerrainStats(
                ptCount, triCount, minZ, maxZ, meanZ,
                totalArea2D, totalArea3D,
                minSlope, maxSlope, meanSlope,
                s0To5, s5To15, s15To30, sAbove30
        );
    }

    /**
     * Computes exact Cut (Déblai) and Fill (Remblai) volumes relative to a horizontal reference plane Z_ref,
     * splitting triangles cleanly along the zero-cut line when they straddle Z_ref.
     */
    public EarthworkResult computeEarthwork(List<Triangle> triangles, double referenceZ) {
        if (triangles == null || triangles.isEmpty()) {
            return new EarthworkResult(referenceZ, 0, 0, 0, 0, 0, 0, referenceZ);
        }
        double[] raw = computeRawCutFill(triangles, referenceZ);
        double balancedZ = solveBalancedElevation(triangles);
        return new EarthworkResult(
                referenceZ,
                raw[0],
                raw[1],
                raw[0] - raw[1],
                raw[2],
                raw[3],
                raw[4],
                balancedZ
        );
    }

    /**
     * Solves via bisection for the horizontal elevation Z where Cut Volume == Fill Volume.
     */
    public double solveBalancedElevation(List<Triangle> triangles) {
        if (triangles == null || triangles.isEmpty()) return 0.0;
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (Triangle t : triangles) {
            for (Point p : t.getPoints()) {
                low = Math.min(low, p.getZ());
                high = Math.max(high, p.getZ());
            }
        }
        if (!Double.isFinite(low) || !Double.isFinite(high)) return 0.0;
        if (Math.abs(high - low) < 1e-9) return low;

        for (int iter = 0; iter < 50; iter++) {
            double mid = 0.5 * (low + high);
            double[] raw = computeRawCutFill(triangles, mid);
            double net = raw[0] - raw[1]; // >0 means too much cut -> raise Z_ref
            if (Math.abs(net) < 1e-6) {
                return mid;
            }
            if (net > 0) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return 0.5 * (low + high);
    }

    private double[] computeRawCutFill(List<Triangle> triangles, double referenceZ) {
        double cutVol = 0.0;
        double fillVol = 0.0;
        double cutArea = 0.0;
        double fillArea = 0.0;
        double neutralArea = 0.0;

        for (Triangle t : triangles) {
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            double h1 = p1.getZ() - referenceZ;
            double h2 = p2.getZ() - referenceZ;
            double h3 = p3.getZ() - referenceZ;
            double a2 = area2D(p1, p2, p3);
            if (a2 < 1e-12) continue;

            double eps = 1e-12;
            boolean pos1 = h1 > eps, pos2 = h2 > eps, pos3 = h3 > eps;
            boolean neg1 = h1 < -eps, neg2 = h2 < -eps, neg3 = h3 < -eps;

            if (!neg1 && !neg2 && !neg3) {
                if (!pos1 && !pos2 && !pos3) {
                    neutralArea += a2;
                } else {
                    cutVol += a2 * (h1 + h2 + h3) / 3.0;
                    cutArea += a2;
                }
            } else if (!pos1 && !pos2 && !pos3) {
                fillVol += a2 * (-(h1 + h2 + h3)) / 3.0;
                fillArea += a2;
            } else {
                // Triangle straddles Z_ref: split into 1 isolated vertex (A) and 2 opposite vertices (B, C)
                Point a, b, c;
                double ha, hb, hc;
                if ((pos1 && !pos2 && !pos3) || (neg1 && !neg2 && !neg3)) {
                    a = p1; ha = h1; b = p2; hb = h2; c = p3; hc = h3;
                } else if ((pos2 && !pos1 && !pos3) || (neg2 && !neg1 && !neg3)) {
                    a = p2; ha = h2; b = p3; hb = h3; c = p1; hc = h1;
                } else {
                    a = p3; ha = h3; b = p1; hb = h1; c = p2; hc = h2;
                }

                // Intersection points where h == 0 along AB and AC
                double tB = ha / (ha - hb);
                double tC = ha / (ha - hc);
                Point b0 = new Point("", a.getX() + tB * (b.getX() - a.getX()), a.getY() + tB * (b.getY() - a.getY()), referenceZ, "");
                Point c0 = new Point("", a.getX() + tC * (c.getX() - a.getX()), a.getY() + tC * (c.getY() - a.getY()), referenceZ, "");

                double subAreaA = area2D(a, b0, c0);
                double subVolA = subAreaA * Math.abs(ha) / 3.0;

                double quadTri1Area = area2D(b, c, c0);
                double quadTri2Area = area2D(b, c0, b0);
                double quadVol = quadTri1Area * (Math.abs(hb) + Math.abs(hc)) / 3.0
                        + quadTri2Area * Math.abs(hb) / 3.0;
                double restArea = quadTri1Area + quadTri2Area;

                if (ha > 0) {
                    cutVol += subVolA;
                    cutArea += subAreaA;
                    fillVol += quadVol;
                    fillArea += restArea;
                } else {
                    fillVol += subVolA;
                    fillArea += subAreaA;
                    cutVol += quadVol;
                    cutArea += restArea;
                }
            }
        }
        return new double[]{cutVol, fillVol, cutArea, fillArea, neutralArea};
    }

    /**
     * Evaluates Z linearly on the first triangle containing (x, y), or returns Double.NaN if outside.
     */
    public static double interpolateZOnSurface(
            List<Triangle> surface,
            TopographicSpatialIndex index,
            double x,
            double y) {
        List<Triangle> candidates = (index != null && !index.isEmpty())
                ? index.queryTriangles(x, x, y, y)
                : surface;
        if (candidates == null || candidates.isEmpty()) {
            return Double.NaN;
        }
        for (Triangle t : candidates) {
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            double dX = x - p3.getX();
            double dY = y - p3.getY();
            double dX21 = p3.getX() - p2.getX();
            double dY12 = p2.getY() - p3.getY();
            double denom = dY12 * (p1.getX() - p3.getX()) + dX21 * (p1.getY() - p3.getY());
            if (Math.abs(denom) < 1e-12) continue;

            double u = (dY12 * dX + dX21 * dY) / denom;
            double v = ((p3.getY() - p1.getY()) * dX + (p1.getX() - p3.getX()) * dY) / denom;
            double w = 1.0 - u - v;
            double eps = -1e-6;
            if (u >= eps && v >= eps && w >= eps) {
                return u * p1.getZ() + v * p2.getZ() + w * p3.getZ();
            }
        }
        return Double.NaN;
    }

    /**
     * Color hex for ΔZ = Z_project - Z_tn: Red/Orange = Déblai (Cut), Green = Neutral, Blue = Remblai (Fill).
     */
    public static String deltaZColorHex(double deltaZ) {
        if (!Double.isFinite(deltaZ)) return "#cbd5e1";
        if (deltaZ < -0.50) return "#dc2626";
        if (deltaZ < -0.02) return "#fb923c";
        if (deltaZ <= 0.02) return "#86efac";
        if (deltaZ <= 0.50) return "#60a5fa";
        return "#2563eb";
    }

    /**
     * Compares two TIN surfaces (TN = Natural Terrain vs Projet = Design Surface) by subdividing each
     * TN triangle into uniform barycentric sub-triangles to compute Cut/Fill volumes and ΔZ distribution.
     * Sign convention: ΔZ = Z_project - Z_tn (< 0 implies Cut/Déblai, > 0 implies Fill/Remblai).
     */
    public SurfaceComparisonResult compareSurfaces(List<Triangle> tnTriangles, List<Triangle> projectTriangles) {
        if (tnTriangles == null || tnTriangles.isEmpty() || projectTriangles == null || projectTriangles.isEmpty()) {
            return new SurfaceComparisonResult(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, Collections.emptyMap());
        }

        TopographicSpatialIndex projectIndex = TopographicSpatialIndex.build(null, projectTriangles, null);
        int n = tnTriangles.size() > 3000 ? 4 : 6;
        double totalSubTris = n * (double) n;

        double overlapArea = 0.0;
        double cutVol = 0.0;
        double fillVol = 0.0;
        double cutArea = 0.0;
        double fillArea = 0.0;
        double neutralArea = 0.0;
        double weightedDzSum = 0.0;
        double minDz = Double.POSITIVE_INFINITY;
        double maxDz = Double.NEGATIVE_INFINITY;
        Map<Triangle, Double> triDeltaMap = new IdentityHashMap<>(tnTriangles.size());

        for (Triangle t : tnTriangles) {
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            double triArea = area2D(p1, p2, p3);
            if (triArea < 1e-12) continue;
            double subArea = triArea / totalSubTris;

            double triOverlap = 0.0;
            double triWeightedDz = 0.0;

            for (int r = 0; r < n; r++) {
                for (int c = 0; c < n - r; c++) {
                    // Upward sub-triangle
                    double u1 = (r + 1.0 / 3.0) / n;
                    double v1 = (c + 1.0 / 3.0) / n;
                    double w1 = 1.0 - u1 - v1;
                    double dz1 = sampleDeltaZ(p1, p2, p3, w1, u1, v1, projectTriangles, projectIndex);
                    if (Double.isFinite(dz1)) {
                        overlapArea += subArea;
                        triOverlap += subArea;
                        triWeightedDz += dz1 * subArea;
                        weightedDzSum += dz1 * subArea;
                        if (dz1 < minDz) minDz = dz1;
                        if (dz1 > maxDz) maxDz = dz1;
                        if (dz1 < -1e-4) {
                            cutVol += subArea * (-dz1);
                            cutArea += subArea;
                        } else if (dz1 > 1e-4) {
                            fillVol += subArea * dz1;
                            fillArea += subArea;
                        } else {
                            neutralArea += subArea;
                        }
                    }

                    // Downward sub-triangle
                    if (r + c + 2 <= n) {
                        double u2 = (r + 2.0 / 3.0) / n;
                        double v2 = (c + 2.0 / 3.0) / n;
                        double w2 = 1.0 - u2 - v2;
                        double dz2 = sampleDeltaZ(p1, p2, p3, w2, u2, v2, projectTriangles, projectIndex);
                        if (Double.isFinite(dz2)) {
                            overlapArea += subArea;
                            triOverlap += subArea;
                            triWeightedDz += dz2 * subArea;
                            weightedDzSum += dz2 * subArea;
                            if (dz2 < minDz) minDz = dz2;
                            if (dz2 > maxDz) maxDz = dz2;
                            if (dz2 < -1e-4) {
                                cutVol += subArea * (-dz2);
                                cutArea += subArea;
                            } else if (dz2 > 1e-4) {
                                fillVol += subArea * dz2;
                                fillArea += subArea;
                            } else {
                                neutralArea += subArea;
                            }
                        }
                    }
                }
            }

            if (triOverlap > 0.0) {
                triDeltaMap.put(t, triWeightedDz / triOverlap);
            }
        }

        if (overlapArea <= 0.0) {
            return new SurfaceComparisonResult(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, Collections.emptyMap());
        }

        return new SurfaceComparisonResult(
                overlapArea,
                cutVol,
                fillVol,
                cutVol - fillVol,
                cutArea,
                fillArea,
                neutralArea,
                minDz,
                maxDz,
                weightedDzSum / overlapArea,
                triDeltaMap
        );
    }

    private double sampleDeltaZ(
            Point p1, Point p2, Point p3,
            double w1, double w2, double w3,
            List<Triangle> projectTriangles,
            TopographicSpatialIndex projectIndex) {
        double sx = w1 * p1.getX() + w2 * p2.getX() + w3 * p3.getX();
        double sy = w1 * p1.getY() + w2 * p2.getY() + w3 * p3.getY();
        double zTn = w1 * p1.getZ() + w2 * p2.getZ() + w3 * p3.getZ();
        double zProj = interpolateZOnSurface(projectTriangles, projectIndex, sx, sy);
        return Double.isNaN(zProj) ? Double.NaN : (zProj - zTn);
    }
}
