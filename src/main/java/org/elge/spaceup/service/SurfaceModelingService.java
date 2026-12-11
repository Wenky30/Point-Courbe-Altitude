package org.elge.spaceup.service;

import org.elge.spaceup.core.TopographicSpatialIndex;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Unified Surface Modeling Engine (Phase 3):
 * orchestrates TIN triangulation, breaklines, outer boundaries, interior holes,
 * persistent surface edits (edge swap / triangle deletion), reconstruction, and contour generation.
 */
public class SurfaceModelingService {

    public record SurfaceSpec(
            List<Point> points,
            double maxEdgeLength,
            List<List<Point>> breaklines,
            List<Point> outerBoundary,
            List<List<Point>> holes,
            Set<String> swappedEdgeKeys,
            Set<String> deletedTriangleKeys,
            Map<String, List<Point>> groupedLinks,
            double equidistance
    ) {}

    public record SurfaceBuildResult(
            List<Triangle> triangles,
            List<ContourSegment> contours,
            List<InterpolationRecord> interpolations,
            TopographicSpatialIndex spatialIndex,
            int duplicateCount,
            int clippedByBoundaryCount,
            int excludedByHolesCount,
            int manuallyDeletedCount,
            int swappedEdgesApplied
    ) {}

    private final TriangulationService triangulationService;
    private final ContourService contourService;

    public SurfaceModelingService() {
        this(new TriangulationService(), new ContourService());
    }

    public SurfaceModelingService(TriangulationService triangulationService, ContourService contourService) {
        this.triangulationService = triangulationService;
        this.contourService = contourService;
    }

    /**
     * Builds or reconstructs the complete terrain surface model (TIN + constraints + boundaries + holes + edits + contours).
     */
    public SurfaceBuildResult buildSurface(SurfaceSpec spec) {
        if (spec == null || spec.points() == null || spec.points().size() < 3) {
            return new SurfaceBuildResult(
                    Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                    TopographicSpatialIndex.empty(), 0, 0, 0, 0, 0);
        }

        // 1. Collect all constraints: breaklines + closed outer boundary + closed hole boundaries
        List<List<Point>> allConstraints = new ArrayList<>();
        if (spec.breaklines() != null) {
            for (List<Point> bl : spec.breaklines()) {
                if (bl != null && bl.size() >= 2) {
                    allConstraints.add(bl);
                }
            }
        }
        boolean hasOuterBoundary = spec.outerBoundary() != null && spec.outerBoundary().size() >= 3;
        if (hasOuterBoundary) {
            allConstraints.add(closeRing(spec.outerBoundary()));
        }
        List<List<Point>> validHoles = new ArrayList<>();
        if (spec.holes() != null) {
            for (List<Point> hole : spec.holes()) {
                if (hole != null && hole.size() >= 3) {
                    validHoles.add(hole);
                    allConstraints.add(closeRing(hole));
                }
            }
        }

        // 2. Triangulate with Conforming Delaunay + maxEdgeLength pruning
        TriangulationService.TriangulationResult triRes = triangulationService.triangulateWithReport(
                spec.points(), spec.maxEdgeLength(), allConstraints);
        List<Triangle> working = new ArrayList<>(triRes.triangles());

        // 3. Apply outer boundary clipping, hole exclusion, and manual triangle deletions
        Set<String> deletedKeys = spec.deletedTriangleKeys() != null ? spec.deletedTriangleKeys() : Collections.emptySet();
        int clippedBoundary = 0;
        int excludedHoles = 0;
        int manuallyDeleted = 0;

        List<Triangle> filtered = new ArrayList<>(working.size());
        for (Triangle t : working) {
            double cx = (t.getP1().getX() + t.getP2().getX() + t.getP3().getX()) / 3.0;
            double cy = (t.getP1().getY() + t.getP2().getY() + t.getP3().getY()) / 3.0;

            if (hasOuterBoundary && !containsPoint2D(spec.outerBoundary(), cx, cy)) {
                clippedBoundary++;
                continue;
            }
            boolean inHole = false;
            for (List<Point> hole : validHoles) {
                if (containsPoint2D(hole, cx, cy)) {
                    inHole = true;
                    break;
                }
            }
            if (inHole) {
                excludedHoles++;
                continue;
            }
            filtered.add(t);
        }

        // 4. Replay persistent surface edge flips (Swap Edge)
        int swapsApplied = 0;
        if (spec.swappedEdgeKeys() != null && !spec.swappedEdgeKeys().isEmpty()) {
            for (String edgeKey : spec.swappedEdgeKeys()) {
                if (applyEdgeSwap(filtered, edgeKey)) {
                    swapsApplied++;
                }
            }
        }

        // 4b. Apply manual triangle deletions (supports deleting either original or swapped triangles)
        if (!deletedKeys.isEmpty()) {
            java.util.Iterator<Triangle> it = filtered.iterator();
            while (it.hasNext()) {
                if (deletedKeys.contains(triangleKey(it.next()))) {
                    it.remove();
                    manuallyDeleted++;
                }
            }
        }

        // 5. Generate contours & spatial index over the reconstructed surface
        Map<String, List<Point>> safeLinks = spec.groupedLinks() != null ? spec.groupedLinks() : Collections.emptyMap();
        double eq = spec.equidistance() > 0 ? spec.equidistance() : 0.5;
        List<ContourSegment> contours = contourService.generateContours(filtered, safeLinks, eq);
        List<InterpolationRecord> interpolations = new ArrayList<>(contourService.getLastInterpolations());
        TopographicSpatialIndex index = TopographicSpatialIndex.build(spec.points(), filtered, contours);

        return new SurfaceBuildResult(
                filtered, contours, interpolations, index,
                triRes.duplicateCount(), clippedBoundary, excludedHoles, manuallyDeleted, swapsApplied);
    }

    /**
     * Attempts a Delaunay-valid convex quad edge flip for the interior edge matching {@code targetEdgeKey}.
     * Returns true if flipped cleanly in {@code triangles}.
     */
    public static boolean applyEdgeSwap(List<Triangle> triangles, String targetEdgeKey) {
        if (triangles == null || targetEdgeKey == null || targetEdgeKey.isBlank()) {
            return false;
        }
        int idx1 = -1;
        int idx2 = -1;
        for (int i = 0; i < triangles.size(); i++) {
            if (triangleHasEdge(triangles.get(i), targetEdgeKey)) {
                if (idx1 < 0) idx1 = i;
                else {
                    idx2 = i;
                    break;
                }
            }
        }
        if (idx1 < 0 || idx2 < 0) {
            return false; // Boundary edge or missing edge
        }

        Triangle t1 = triangles.get(idx1);
        Triangle t2 = triangles.get(idx2);
        Point[] shared = findSharedEdgeVertices(t1, targetEdgeKey);
        if (shared == null) return false;
        Point a = shared[0];
        Point b = shared[1];
        Point c = oppositeVertex(t1, targetEdgeKey);
        Point d = oppositeVertex(t2, targetEdgeKey);
        if (c == null || d == null || vertexKey(c).equals(vertexKey(d))) {
            return false;
        }

        if (!isStrictlyConvexQuad(a, c, b, d)) {
            return false;
        }

        triangles.set(idx1, new Triangle(c, d, a));
        triangles.set(idx2, new Triangle(d, c, b));
        return true;
    }

    private static boolean isStrictlyConvexQuad(Point a, Point c, Point b, Point d) {
        double cross1 = cross2D(a, c, b);
        double cross2 = cross2D(c, b, d);
        double cross3 = cross2D(b, d, a);
        double cross4 = cross2D(d, a, c);
        double eps = 1e-9;
        boolean allPos = cross1 > eps && cross2 > eps && cross3 > eps && cross4 > eps;
        boolean allNeg = cross1 < -eps && cross2 < -eps && cross3 < -eps && cross4 < -eps;
        return allPos || allNeg;
    }

    private static double cross2D(Point p1, Point p2, Point p3) {
        return (p2.getX() - p1.getX()) * (p3.getY() - p2.getY())
                - (p2.getY() - p1.getY()) * (p3.getX() - p2.getX());
    }

    private static boolean triangleHasEdge(Triangle t, String key) {
        return edgeKey(t.getP1(), t.getP2()).equals(key)
                || edgeKey(t.getP2(), t.getP3()).equals(key)
                || edgeKey(t.getP3(), t.getP1()).equals(key);
    }

    private static Point[] findSharedEdgeVertices(Triangle t, String key) {
        if (edgeKey(t.getP1(), t.getP2()).equals(key)) return new Point[]{t.getP1(), t.getP2()};
        if (edgeKey(t.getP2(), t.getP3()).equals(key)) return new Point[]{t.getP2(), t.getP3()};
        if (edgeKey(t.getP3(), t.getP1()).equals(key)) return new Point[]{t.getP3(), t.getP1()};
        return null;
    }

    private static Point oppositeVertex(Triangle t, String key) {
        if (edgeKey(t.getP1(), t.getP2()).equals(key)) return t.getP3();
        if (edgeKey(t.getP2(), t.getP3()).equals(key)) return t.getP1();
        if (edgeKey(t.getP3(), t.getP1()).equals(key)) return t.getP2();
        return null;
    }

    private static List<Point> closeRing(List<Point> ring) {
        List<Point> closed = new ArrayList<>(ring.size() + 1);
        closed.addAll(ring);
        Point first = ring.get(0);
        Point last = ring.get(ring.size() - 1);
        if (Math.hypot(first.getX() - last.getX(), first.getY() - last.getY()) > 1e-6) {
            closed.add(first);
        }
        return closed;
    }

    /**
     * Standard even-odd ray-casting 2D point-in-polygon test.
     */
    public static boolean containsPoint2D(List<Point> polygon, double x, double y) {
        if (polygon == null || polygon.size() < 3) return false;
        boolean inside = false;
        int n = polygon.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = polygon.get(i).getX();
            double yi = polygon.get(i).getY();
            double xj = polygon.get(j).getX();
            double yj = polygon.get(j).getY();
            boolean intersect = ((yi > y) != (yj > y))
                    && (x < (xj - xi) * (y - yi) / (yj - yi) + xi);
            if (intersect) {
                inside = !inside;
            }
        }
        return inside;
    }

    public static String vertexKey(Point p) {
        return String.format(Locale.US, "%.5f,%.5f", p.getX(), p.getY());
    }

    public static String edgeKey(Point a, Point b) {
        String ka = vertexKey(a);
        String kb = vertexKey(b);
        return ka.compareTo(kb) <= 0 ? ka + "<->" + kb : kb + "<->" + ka;
    }

    public static String triangleKey(Triangle t) {
        String[] keys = new String[]{
                vertexKey(t.getP1()),
                vertexKey(t.getP2()),
                vertexKey(t.getP3())
        };
        Arrays.sort(keys);
        return keys[0] + "|" + keys[1] + "|" + keys[2];
    }

    public static Set<String> emptyStringSet() {
        return new HashSet<>();
    }
}
