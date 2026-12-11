package org.elge.spaceup.core;

import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.index.strtree.STRtree;

import java.util.Collections;
import java.util.List;

/**
 * JTS STRtree-backed spatial index for fast 2D hit-testing and Z interpolation on large surveys.
 */
public class TopographicSpatialIndex {

    private final STRtree pointTree;
    private final STRtree triangleTree;
    private final STRtree contourTree;
    private final double minX;
    private final double maxX;
    private final double minY;
    private final double maxY;
    private final double minZ;
    private final double maxZ;
    private final boolean empty;

    private TopographicSpatialIndex(
            STRtree pointTree,
            STRtree triangleTree,
            STRtree contourTree,
            double minX, double maxX,
            double minY, double maxY,
            double minZ, double maxZ,
            boolean empty) {
        this.pointTree = pointTree;
        this.triangleTree = triangleTree;
        this.contourTree = contourTree;
        this.minX = minX;
        this.maxX = maxX;
        this.minY = minY;
        this.maxY = maxY;
        this.minZ = minZ;
        this.maxZ = maxZ;
        this.empty = empty;
    }

    public static TopographicSpatialIndex empty() {
        return new TopographicSpatialIndex(new STRtree(), new STRtree(), new STRtree(), 0, 0, 0, 0, 0, 0, true);
    }

    public static TopographicSpatialIndex build(List<Point> points, List<Triangle> triangles, List<ContourSegment> contours) {
        STRtree pTree = new STRtree();
        STRtree tTree = new STRtree();
        STRtree cTree = new STRtree();

        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        boolean hasPoints = points != null && !points.isEmpty();
        boolean hasTriangles = triangles != null && !triangles.isEmpty();
        boolean hasContours = contours != null && !contours.isEmpty();

        if (hasPoints) {
            for (Point p : points) {
                if (p == null) continue;
                minX = Math.min(minX, p.getX());
                maxX = Math.max(maxX, p.getX());
                minY = Math.min(minY, p.getY());
                maxY = Math.max(maxY, p.getY());
                minZ = Math.min(minZ, p.getZ());
                maxZ = Math.max(maxZ, p.getZ());
                pTree.insert(new Envelope(p.getX(), p.getX(), p.getY(), p.getY()), p);
            }
        } else {
            minX = maxX = minY = maxY = minZ = maxZ = 0;
        }

        if (hasTriangles) {
            for (Triangle t : triangles) {
                if (t == null) continue;
                double tMinX = Math.min(t.getP1().getX(), Math.min(t.getP2().getX(), t.getP3().getX()));
                double tMaxX = Math.max(t.getP1().getX(), Math.max(t.getP2().getX(), t.getP3().getX()));
                double tMinY = Math.min(t.getP1().getY(), Math.min(t.getP2().getY(), t.getP3().getY()));
                double tMaxY = Math.max(t.getP1().getY(), Math.max(t.getP2().getY(), t.getP3().getY()));
                tTree.insert(new Envelope(tMinX, tMaxX, tMinY, tMaxY), t);
            }
        }

        if (hasContours) {
            for (ContourSegment s : contours) {
                if (s == null) continue;
                cTree.insert(new Envelope(s.getX1(), s.getX2(), s.getY1(), s.getY2()), s);
            }
        }

        pTree.build();
        tTree.build();
        cTree.build();

        return new TopographicSpatialIndex(pTree, tTree, cTree, minX, maxX, minY, maxY, minZ, maxZ, !hasPoints && !hasTriangles && !hasContours);
    }

    @SuppressWarnings("unchecked")
    public List<Point> queryPoints(double qMinX, double qMaxX, double qMinY, double qMaxY) {
        if (empty) return Collections.emptyList();
        return (List<Point>) pointTree.query(new Envelope(qMinX, qMaxX, qMinY, qMaxY));
    }

    @SuppressWarnings("unchecked")
    public List<Triangle> queryTriangles(double qMinX, double qMaxX, double qMinY, double qMaxY) {
        if (empty) return Collections.emptyList();
        return (List<Triangle>) triangleTree.query(new Envelope(qMinX, qMaxX, qMinY, qMaxY));
    }

    @SuppressWarnings("unchecked")
    public List<ContourSegment> queryContours(double qMinX, double qMaxX, double qMinY, double qMaxY) {
        if (empty) return Collections.emptyList();
        return (List<ContourSegment>) contourTree.query(new Envelope(qMinX, qMaxX, qMinY, qMaxY));
    }

    public boolean isEmpty() { return empty; }
    public double getMinX() { return minX; }
    public double getMaxX() { return maxX; }
    public double getMinY() { return minY; }
    public double getMaxY() { return maxY; }
    public double getMinZ() { return minZ; }
    public double getMaxZ() { return maxZ; }
}
