package org.elge.spaceup.service;

import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Topographic Quality Assurance / Quality Control (QA/QC) audit service:
 * detects XY duplicates with Z discrepancy, local TIN Z spikes/pits (outliers),
 * and sliver/degenerate triangles.
 */
public class TerrainQaService {

    public record DuplicatePair(Point first, Point duplicate, double distanceXY, double deltaZ) {}

    public record ElevationOutlier(Point point, double neighborMeanZ, double deviationZ, int neighborCount) {}

    public record DegenerateTriangle(Triangle triangle, double minAngleDeg, double area2D) {}

    public record QaReport(
            int totalPoints,
            int totalTriangles,
            List<DuplicatePair> duplicates,
            List<ElevationOutlier> outliers,
            List<DegenerateTriangle> slivers
    ) {}

    public QaReport audit(List<Point> points, List<Triangle> triangles) {
        return audit(points, triangles, 1.5, 5.0);
    }

    /**
     * Audits survey points and TIN triangles for duplicates, elevation outliers, and sliver triangles.
     *
     * @param points            survey point list
     * @param triangles         TIN triangles
     * @param minOutlierDeltaM  minimum |Z - neighborMeanZ| threshold in meters to flag an elevation spike/pit
     * @param minSliverAngleDeg minimum interior triangle angle in degrees below which a triangle is flagged as a sliver
     */
    public QaReport audit(List<Point> points, List<Triangle> triangles, double minOutlierDeltaM, double minSliverAngleDeg) {
        List<Point> safePoints = points != null ? points : Collections.emptyList();
        List<Triangle> safeTris = triangles != null ? triangles : Collections.emptyList();

        // 1. XY Duplicates (within 0.01 m)
        List<DuplicatePair> duplicates = new ArrayList<>();
        Map<String, Point> seenByGrid = new LinkedHashMap<>();
        for (Point p : safePoints) {
            if (p == null) continue;
            String key = String.format(Locale.US, "%.2f,%.2f", p.getX(), p.getY());
            Point first = seenByGrid.get(key);
            if (first != null) {
                double dist = Math.hypot(p.getX() - first.getX(), p.getY() - first.getY());
                if (dist <= 0.01) {
                    duplicates.add(new DuplicatePair(first, p, dist, p.getZ() - first.getZ()));
                }
            } else {
                seenByGrid.put(key, p);
            }
        }

        // 2. Local TIN Z Outliers + 3. Degenerate / Sliver Triangles
        Map<Point, Set<Point>> adjacency = new HashMap<>();
        List<DegenerateTriangle> slivers = new ArrayList<>();

        for (Triangle t : safeTris) {
            if (t == null || t.getP1() == null || t.getP2() == null || t.getP3() == null) continue;
            Point a = t.getP1(), b = t.getP2(), c = t.getP3();
            adjacency.computeIfAbsent(a, k -> new HashSet<>()).addAll(List.of(b, c));
            adjacency.computeIfAbsent(b, k -> new HashSet<>()).addAll(List.of(a, c));
            adjacency.computeIfAbsent(c, k -> new HashSet<>()).addAll(List.of(a, b));

            double area2D = TerrainAnalysisService.area2D(a, b, c);
            double minAngle = computeMinAngleDeg(a, b, c);
            if (area2D < 1e-4 || minAngle < minSliverAngleDeg) {
                slivers.add(new DegenerateTriangle(t, minAngle, area2D));
            }
        }

        List<ElevationOutlier> outliers = new ArrayList<>();
        double effectiveThreshold = Math.max(0.1, minOutlierDeltaM);
        for (Map.Entry<Point, Set<Point>> entry : adjacency.entrySet()) {
            Point p = entry.getKey();
            Set<Point> neighbors = entry.getValue();
            if (neighbors.size() < 3) continue;

            double sumZ = 0.0;
            double minNz = Double.POSITIVE_INFINITY;
            double maxNz = Double.NEGATIVE_INFINITY;
            for (Point n : neighbors) {
                sumZ += n.getZ();
                if (n.getZ() < minNz) minNz = n.getZ();
                if (n.getZ() > maxNz) maxNz = n.getZ();
            }
            double meanZ = sumZ / neighbors.size();
            double dev = p.getZ() - meanZ;
            double neighborSpan = maxNz - minNz;
            // Flag if point sticks strictly above/below neighbor envelope by at least effectiveThreshold
            boolean outsideEnvelope = (p.getZ() > maxNz + effectiveThreshold * 0.5) || (p.getZ() < minNz - effectiveThreshold * 0.5);
            if (Math.abs(dev) >= effectiveThreshold && (outsideEnvelope || Math.abs(dev) > Math.max(effectiveThreshold, neighborSpan))) {
                outliers.add(new ElevationOutlier(p, meanZ, dev, neighbors.size()));
            }
        }

        return new QaReport(safePoints.size(), safeTris.size(), duplicates, outliers, slivers);
    }

    private static double computeMinAngleDeg(Point p1, Point p2, Point p3) {
        double a = Math.hypot(p2.getX() - p3.getX(), p2.getY() - p3.getY());
        double b = Math.hypot(p1.getX() - p3.getX(), p1.getY() - p3.getY());
        double c = Math.hypot(p1.getX() - p2.getX(), p1.getY() - p2.getY());
        if (a < 1e-9 || b < 1e-9 || c < 1e-9) return 0.0;

        double cosA = clampCos((b * b + c * c - a * a) / (2 * b * c));
        double cosB = clampCos((a * a + c * c - b * b) / (2 * a * c));
        double cosC = clampCos((a * a + b * b - c * c) / (2 * a * b));

        double angA = Math.toDegrees(Math.acos(cosA));
        double angB = Math.toDegrees(Math.acos(cosB));
        double angC = Math.toDegrees(Math.acos(cosC));
        return Math.min(angA, Math.min(angB, angC));
    }

    private static double clampCos(double v) {
        return Math.max(-1.0, Math.min(1.0, v));
    }
}
