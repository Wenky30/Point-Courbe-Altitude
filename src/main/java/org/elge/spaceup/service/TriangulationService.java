package org.elge.spaceup.service;

import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.triangulate.DelaunayTriangulationBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class TriangulationService {

    public record DeduplicationResult(List<Point> uniquePoints, int duplicateCount) {}

    public record TriangulationResult(List<Triangle> triangles, int duplicateCount) {}

    private final GeometryFactory geometryFactory = new GeometryFactory();
    private volatile int lastDuplicateCount = 0;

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
        return triangulateWithReport(points).triangles();
    }

    /**
     * Performs Delaunay triangulation after XY deduplication and reports how many duplicate points were skipped.
     */
    public TriangulationResult triangulateWithReport(List<Point> points) {
        DeduplicationResult dedup = deduplicateByXY(points);
        this.lastDuplicateCount = dedup.duplicateCount();
        List<Point> uniquePoints = dedup.uniquePoints();

        if (uniquePoints.size() < 3) {
            return new TriangulationResult(new ArrayList<>(), dedup.duplicateCount());
        }

        DelaunayTriangulationBuilder builder = new DelaunayTriangulationBuilder();
        List<Coordinate> coordinates = new ArrayList<>(uniquePoints.size());
        Map<String, Point> coordToPointMap = new LinkedHashMap<>(uniquePoints.size());

        for (Point p : uniquePoints) {
            coordinates.add(p.toCoordinate());
            coordToPointMap.put(formatCoordKey(p.getX(), p.getY()), p);
        }

        builder.setSites(coordinates);
        Geometry triangleGeometries = builder.getTriangles(geometryFactory);

        List<Triangle> result = new ArrayList<>(triangleGeometries.getNumGeometries());
        for (int i = 0; i < triangleGeometries.getNumGeometries(); i++) {
            Geometry geom = triangleGeometries.getGeometryN(i);
            Coordinate[] coords = geom.getCoordinates();
            if (coords.length < 3) continue;

            Point p1 = coordToPointMap.get(formatCoordKey(coords[0].x, coords[0].y));
            Point p2 = coordToPointMap.get(formatCoordKey(coords[1].x, coords[1].y));
            Point p3 = coordToPointMap.get(formatCoordKey(coords[2].x, coords[2].y));

            if (p1 != null && p2 != null && p3 != null) {
                result.add(new Triangle(p1, p2, p3));
            }
        }

        return new TriangulationResult(result, dedup.duplicateCount());
    }

    public int getLastDuplicateCount() {
        return lastDuplicateCount;
    }

    private static String formatCoordKey(double x, double y) {
        return String.format(Locale.US, "%.6f,%.6f", x, y);
    }
}
