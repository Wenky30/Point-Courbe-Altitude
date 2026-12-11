package org.elge.spaceup.service;

import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.MultiPoint;
import org.locationtech.jts.triangulate.ConformingDelaunayTriangulationBuilder;
import org.locationtech.jts.triangulate.DelaunayTriangulationBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

public class TriangulationService {

    private static final Logger LOGGER = Logger.getLogger(TriangulationService.class.getName());

    public record DeduplicationResult(List<Point> uniquePoints, int duplicateCount) {}

    public record TriangulationResult(List<Triangle> triangles, int duplicateCount) {}

    private record BreakSegment(Point a, Point b, double dx, double dy, double lenSq) {}

    private final GeometryFactory geometryFactory = new GeometryFactory();
    private volatile int lastDuplicateCount = 0;
    private volatile int lastSteinerCount = 0;

    /**
     * Deduplicates points sharing identical (X, Y) coordinates within 1e-6 precision.
     * Keeps the first encountered point and counts duplicates.
     */
    public DeduplicationResult deduplicateByXY(List<Point> points) {
        if (points == null || points.isEmpty()) {
            return new DeduplicationResult(new ArrayList<>(), 0);
        }
        Map<String, Point> uniqueByXY = new LinkedHashMap<>();
        int duplicates = 0;
        for (Point p : points) {
            if (p == null) continue;
            String key = formatCoordKey(p.getX(), p.getY());
            if (uniqueByXY.containsKey(key)) {
                duplicates++;
            } else {
                uniqueByXY.put(key, p);
            }
        }
        return new DeduplicationResult(new ArrayList<>(uniqueByXY.values()), duplicates);
    }

    public List<Triangle> triangulate(List<Point> points) {
        return triangulateWithReport(points, 0.0).triangles();
    }

    public TriangulationResult triangulateWithReport(List<Point> points) {
        return triangulateWithReport(points, 0.0);
    }

    /**
     * Performs Delaunay triangulation after XY deduplication and optionally prunes triangles
     * whose longest edge exceeds {@code maxEdgeLength} (> 0) to clean up concave survey boundaries.
     */
    public TriangulationResult triangulateWithReport(List<Point> points, double maxEdgeLength) {
        return triangulateWithReport(points, maxEdgeLength, Collections.emptyList());
    }

    /**
     * Performs Delaunay triangulation with optional breakline constraints (conforming Delaunay TIN)
     * and optional boundary edge pruning ({@code maxEdgeLength} > 0).
     */
    public TriangulationResult triangulateWithReport(
            List<Point> points,
            double maxEdgeLength,
            List<List<Point>> breaklines) {
        DeduplicationResult dedup = deduplicateByXY(points);
        this.lastDuplicateCount = dedup.duplicateCount();
        this.lastSteinerCount = 0;
        List<Point> uniquePoints = dedup.uniquePoints();

        List<Coordinate> coordinates = new ArrayList<>(uniquePoints.size());
        Map<String, Point> coordToPointMap = new LinkedHashMap<>(uniquePoints.size());

        for (Point p : uniquePoints) {
            coordinates.add(p.toCoordinate());
            coordToPointMap.put(formatCoordKey(p.getX(), p.getY()), p);
        }

        List<LineString> constraintLines = new ArrayList<>();
        List<BreakSegment> breakSegments = new ArrayList<>();

        if (breaklines != null && !breaklines.isEmpty()) {
            for (List<Point> polyline : breaklines) {
                if (polyline == null || polyline.size() < 2) continue;
                List<Point> cleanedLine = new ArrayList<>(polyline.size());
                for (Point raw : polyline) {
                    if (raw == null || !Double.isFinite(raw.getX()) || !Double.isFinite(raw.getY()) || !Double.isFinite(raw.getZ())) {
                        continue;
                    }
                    String key = formatCoordKey(raw.getX(), raw.getY());
                    Point canonical = coordToPointMap.get(key);
                    if (canonical == null) {
                        canonical = raw;
                        coordToPointMap.put(key, canonical);
                        coordinates.add(canonical.toCoordinate());
                    }
                    if (cleanedLine.isEmpty() || distSq(cleanedLine.get(cleanedLine.size() - 1), canonical) > 1e-12) {
                        cleanedLine.add(canonical);
                    }
                }
                if (cleanedLine.size() >= 2) {
                    Coordinate[] lineCoords = new Coordinate[cleanedLine.size()];
                    for (int i = 0; i < cleanedLine.size(); i++) {
                        lineCoords[i] = cleanedLine.get(i).toCoordinate();
                        if (i > 0) {
                            Point a = cleanedLine.get(i - 1);
                            Point b = cleanedLine.get(i);
                            double dx = b.getX() - a.getX();
                            double dy = b.getY() - a.getY();
                            double lenSq = dx * dx + dy * dy;
                            if (lenSq > 1e-12) {
                                breakSegments.add(new BreakSegment(a, b, dx, dy, lenSq));
                            }
                        }
                    }
                    constraintLines.add(geometryFactory.createLineString(lineCoords));
                }
            }
        }

        if (coordToPointMap.size() < 3) {
            return new TriangulationResult(new ArrayList<>(), dedup.duplicateCount());
        }

        Geometry triangleGeometries;
        if (constraintLines.isEmpty()) {
            DelaunayTriangulationBuilder builder = new DelaunayTriangulationBuilder();
            builder.setSites(coordinates);
            triangleGeometries = builder.getTriangles(geometryFactory);
        } else {
            triangleGeometries = buildConformingTriangles(coordinates, constraintLines);
        }

        int[] steinerSeq = new int[]{0};
        List<Triangle> result = new ArrayList<>(triangleGeometries.getNumGeometries());
        for (int i = 0; i < triangleGeometries.getNumGeometries(); i++) {
            Geometry geom = triangleGeometries.getGeometryN(i);
            Coordinate[] coords = geom.getCoordinates();
            if (coords.length < 3) continue;

            Point p1 = resolveTriangleVertex(coords[0], coordToPointMap, breakSegments, steinerSeq);
            Point p2 = resolveTriangleVertex(coords[1], coordToPointMap, breakSegments, steinerSeq);
            Point p3 = resolveTriangleVertex(coords[2], coordToPointMap, breakSegments, steinerSeq);

            if (p1 != null && p2 != null && p3 != null) {
                if (maxEdgeLength > 0 && exceedsMaxEdge(p1, p2, p3, maxEdgeLength)) {
                    continue;
                }
                result.add(new Triangle(p1, p2, p3));
            }
        }

        this.lastSteinerCount = steinerSeq[0];
        return new TriangulationResult(result, dedup.duplicateCount());
    }

    private Geometry buildConformingTriangles(List<Coordinate> coordinates, List<LineString> constraintLines) {
        MultiPoint sitesGeom = geometryFactory.createMultiPointFromCoords(coordinates.toArray(new Coordinate[0]));
        MultiLineString constraintsGeom = geometryFactory.createMultiLineString(constraintLines.toArray(new LineString[0]));

        double[] tolerances = new double[]{1e-5, 1e-3, 1e-2};
        RuntimeException lastEx = null;
        for (double tol : tolerances) {
            try {
                ConformingDelaunayTriangulationBuilder builder = new ConformingDelaunayTriangulationBuilder();
                builder.setSites(sitesGeom);
                builder.setConstraints(constraintsGeom);
                builder.setTolerance(tol);
                return builder.getTriangles(geometryFactory);
            } catch (RuntimeException ex) {
                lastEx = ex;
                LOGGER.log(Level.FINE, "Conforming Delaunay retry with tolerance=" + tol + " failed: " + ex.getMessage());
            }
        }
        LOGGER.log(Level.WARNING, "Échec du TIN contraint avec lignes de rupture, repli sur Delaunay standard.", lastEx);
        DelaunayTriangulationBuilder fallback = new DelaunayTriangulationBuilder();
        fallback.setSites(coordinates);
        return fallback.getTriangles(geometryFactory);
    }

    private Point resolveTriangleVertex(
            Coordinate c,
            Map<String, Point> coordToPointMap,
            List<BreakSegment> breakSegments,
            int[] steinerSeq) {
        String key = formatCoordKey(c.x, c.y);
        Point existing = coordToPointMap.get(key);
        if (existing != null) {
            return existing;
        }

        // Steiner vertex introduced by Conforming Delaunay along a breakline segment:
        // linearly interpolate Z along the nearest breakline segment to preserve linear grade.
        double z = Double.isFinite(c.z) ? c.z : 0.0;
        if (!breakSegments.isEmpty()) {
            double bestDistSq = Double.POSITIVE_INFINITY;
            double bestZ = z;
            for (BreakSegment seg : breakSegments) {
                double t = ((c.x - seg.a().getX()) * seg.dx() + (c.y - seg.a().getY()) * seg.dy()) / seg.lenSq();
                t = Math.max(0.0, Math.min(1.0, t));
                double projX = seg.a().getX() + t * seg.dx();
                double projY = seg.a().getY() + t * seg.dy();
                double dSq = (c.x - projX) * (c.x - projX) + (c.y - projY) * (c.y - projY);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestZ = seg.a().getZ() + t * (seg.b().getZ() - seg.a().getZ());
                }
            }
            z = bestZ;
        }

        Point steiner = new Point("BL_" + (++steinerSeq[0]), c.x, c.y, z, "RUPTURE");
        coordToPointMap.put(key, steiner);
        return steiner;
    }

    public int getLastSteinerCount() {
        return lastSteinerCount;
    }

    private static boolean exceedsMaxEdge(Point p1, Point p2, Point p3, double maxEdgeLength) {
        double maxSq = maxEdgeLength * maxEdgeLength;
        double d12 = distSq(p1, p2);
        double d23 = distSq(p2, p3);
        double d31 = distSq(p3, p1);
        return d12 > maxSq || d23 > maxSq || d31 > maxSq;
    }

    private static double distSq(Point a, Point b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        return dx * dx + dy * dy;
    }

    public int getLastDuplicateCount() {
        return lastDuplicateCount;
    }

    private static String formatCoordKey(double x, double y) {
        return String.format(Locale.US, "%.6f,%.6f", x, y);
    }
}
