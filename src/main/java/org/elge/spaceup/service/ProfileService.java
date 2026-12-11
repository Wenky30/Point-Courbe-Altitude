package org.elge.spaceup.service;

import org.elge.spaceup.core.TopographicSpatialIndex;
import org.elge.spaceup.model.AlignmentAxis;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Computes exact longitudinal topographic profiles along a polyline alignment over a TIN surface.
 */
public class ProfileService {

    public record ProfileSample(
            double distance,
            double x,
            double y,
            double z,
            double slopePctFromPrev
    ) {}

    public record ProfileResult(
            List<ProfileSample> samples,
            double totalLength2D,
            double totalLength3D,
            double minZ,
            double maxZ,
            double totalAscent,
            double totalDescent
    ) {}

    public record ChainageMark(
            double stationM,
            String pkLabel,
            double x,
            double y,
            double azimuthGrad
    ) {}

    public record CrossSection(
            ChainageMark mark,
            double halfWidthM,
            ProfileResult tnProfile,
            ProfileResult projectProfile
    ) {}

    public static String formatPK(double stationM) {
        double safe = Math.max(0.0, stationM);
        int km = (int) Math.floor(safe / 1000.0);
        double rem = safe - km * 1000.0;
        return String.format(Locale.US, "%d+%06.2f", km, rem);
    }

    /**
     * Computes stationing (chaînage / PK) marks along an alignment axis at regular intervals.
     */
    public static List<ChainageMark> computeChainage(AlignmentAxis axis) {
        if (axis == null || axis.getVertices().size() < 2) {
            return Collections.emptyList();
        }
        List<Point> verts = axis.getVertices();
        double step = axis.getChainageIntervalM() > 0 ? axis.getChainageIntervalM() : 20.0;
        List<ChainageMark> marks = new ArrayList<>();

        double cumDist = 0.0;
        double nextStation = step;

        for (int i = 0; i < verts.size() - 1; i++) {
            Point a = verts.get(i);
            Point b = verts.get(i + 1);
            double dx = b.getX() - a.getX();
            double dy = b.getY() - a.getY();
            double segLen = Math.hypot(dx, dy);
            if (segLen < 1e-9) continue;

            double azGrad = Math.atan2(dx, dy) * (200.0 / Math.PI);
            if (azGrad < 0) azGrad += 400.0;

            if (marks.isEmpty()) {
                marks.add(new ChainageMark(0.0, formatPK(0.0), a.getX(), a.getY(), azGrad));
            }

            while (nextStation <= cumDist + segLen - 1e-6) {
                double t = (nextStation - cumDist) / segLen;
                double mx = a.getX() + t * dx;
                double my = a.getY() + t * dy;
                marks.add(new ChainageMark(nextStation, formatPK(nextStation), mx, my, azGrad));
                nextStation += step;
            }

            cumDist += segLen;
            if (i == verts.size() - 2) {
                marks.add(new ChainageMark(cumDist, formatPK(cumDist), b.getX(), b.getY(), azGrad));
            }
        }
        return marks;
    }

    /**
     * Generates perpendicular cross-sections (profils en travers) of half-width ±{@code halfWidthM}
     * at every PK station along {@code axis}, evaluating both TN and optional Projet surfaces.
     */
    public List<CrossSection> computeCrossSections(
            AlignmentAxis axis,
            double halfWidthM,
            List<Triangle> tnTriangles,
            List<Triangle> projectTriangles) {
        if (axis == null || axis.getVertices().size() < 2 || tnTriangles == null || tnTriangles.isEmpty() || halfWidthM <= 0) {
            return Collections.emptyList();
        }
        List<ChainageMark> marks = computeChainage(axis);
        if (marks.isEmpty()) return Collections.emptyList();

        TopographicSpatialIndex tnIndex = TopographicSpatialIndex.build(null, tnTriangles, null);
        TopographicSpatialIndex projIndex = (projectTriangles != null && !projectTriangles.isEmpty())
                ? TopographicSpatialIndex.build(null, projectTriangles, null)
                : null;

        List<CrossSection> sections = new ArrayList<>(marks.size());
        for (ChainageMark mark : marks) {
            double rad = mark.azimuthGrad() * (Math.PI / 200.0);
            double tx = Math.sin(rad);
            double ty = Math.cos(rad);
            // Left -> Right perpendicular axis
            Point leftPt = new Point("L", mark.x() - ty * halfWidthM, mark.y() + tx * halfWidthM, 0, "PT");
            Point rightPt = new Point("R", mark.x() + ty * halfWidthM, mark.y() - tx * halfWidthM, 0, "PT");
            List<Point> transect = List.of(leftPt, rightPt);

            ProfileResult tnProf = computeProfile(transect, tnTriangles, tnIndex);
            ProfileResult projProf = projIndex != null
                    ? computeProfile(transect, projectTriangles, projIndex)
                    : null;
            sections.add(new CrossSection(mark, halfWidthM, tnProf, projProf));
        }
        return sections;
    }

    public ProfileResult computeProfile(List<Point> alignment, List<Triangle> triangles) {
        if (alignment == null || alignment.size() < 2 || triangles == null || triangles.isEmpty()) {
            return new ProfileResult(Collections.emptyList(), 0, 0, 0, 0, 0, 0);
        }
        TopographicSpatialIndex index = TopographicSpatialIndex.build(null, triangles, null);
        return computeProfile(alignment, triangles, index);
    }

    /**
     * Computes a piecewise-exact profile along the alignment polyline by intersecting every TIN edge
     * crossed by each alignment segment.
     */
    public ProfileResult computeProfile(List<Point> alignment, List<Triangle> triangles, TopographicSpatialIndex index) {
        if (alignment == null || alignment.size() < 2 || triangles == null || triangles.isEmpty()) {
            return new ProfileResult(Collections.emptyList(), 0, 0, 0, 0, 0, 0);
        }

        List<ProfileSample> samples = new ArrayList<>();
        double cumulativeDist = 0.0;
        double totalLength3D = 0.0;
        double minZ = Double.POSITIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        double totalAscent = 0.0;
        double totalDescent = 0.0;
        ProfileSample prevSample = null;

        for (int segIdx = 0; segIdx < alignment.size() - 1; segIdx++) {
            Point a = alignment.get(segIdx);
            Point b = alignment.get(segIdx + 1);
            double segLen = Math.hypot(b.getX() - a.getX(), b.getY() - a.getY());
            if (segLen < 1e-9) continue;

            List<Double> tValues = collectIntersectionParameters(a, b, triangles, index);
            for (double t : tValues) {
                double wx = a.getX() + t * (b.getX() - a.getX());
                double wy = a.getY() + t * (b.getY() - a.getY());
                double wz = interpolateZ(wx, wy, triangles, index);
                if (Double.isNaN(wz)) continue;

                double d = cumulativeDist + t * segLen;
                if (prevSample != null && Math.abs(d - prevSample.distance()) < 1e-6) {
                    continue;
                }

                double slopePct = 0.0;
                if (prevSample != null) {
                    double dd = d - prevSample.distance();
                    double dz = wz - prevSample.z();
                    totalLength3D += Math.hypot(dd, dz);
                    if (dd > 1e-9) {
                        slopePct = (dz / dd) * 100.0;
                    }
                    if (dz > 0) totalAscent += dz;
                    else totalDescent += -dz;
                }

                ProfileSample sample = new ProfileSample(d, wx, wy, wz, slopePct);
                samples.add(sample);
                minZ = Math.min(minZ, wz);
                maxZ = Math.max(maxZ, wz);
                prevSample = sample;
            }
            cumulativeDist += segLen;
        }

        if (!Double.isFinite(minZ)) {
            minZ = 0.0;
            maxZ = 0.0;
        }

        return new ProfileResult(samples, cumulativeDist, totalLength3D, minZ, maxZ, totalAscent, totalDescent);
    }

    private List<Double> collectIntersectionParameters(
            Point a, Point b, List<Triangle> triangles, TopographicSpatialIndex index) {
        List<Double> rawT = new ArrayList<>();
        rawT.add(0.0);
        rawT.add(1.0);

        double minX = Math.min(a.getX(), b.getX());
        double maxX = Math.max(a.getX(), b.getX());
        double minY = Math.min(a.getY(), b.getY());
        double maxY = Math.max(a.getY(), b.getY());

        List<Triangle> candidates = (index != null)
                ? index.queryTriangles(minX, maxX, minY, maxY)
                : triangles;

        for (Triangle tri : candidates) {
            addEdgeIntersection(a, b, tri.getP1(), tri.getP2(), rawT);
            addEdgeIntersection(a, b, tri.getP2(), tri.getP3(), rawT);
            addEdgeIntersection(a, b, tri.getP3(), tri.getP1(), rawT);
        }

        Collections.sort(rawT);
        List<Double> unique = new ArrayList<>(rawT.size());
        for (double t : rawT) {
            if (unique.isEmpty() || Math.abs(t - unique.get(unique.size() - 1)) > 1e-6) {
                unique.add(t);
            }
        }
        return unique;
    }

    private void addEdgeIntersection(Point a, Point b, Point c, Point d, List<Double> outT) {
        double rX = b.getX() - a.getX();
        double rY = b.getY() - a.getY();
        double sX = d.getX() - c.getX();
        double sY = d.getY() - c.getY();

        double denom = rX * sY - rY * sX;
        if (Math.abs(denom) < 1e-12) return;

        double qpx = c.getX() - a.getX();
        double qpy = c.getY() - a.getY();
        double t = (qpx * sY - qpy * sX) / denom;
        double u = (qpx * rY - qpy * rX) / denom;

        if (t > 1e-6 && t < 1.0 - 1e-6 && u >= -1e-6 && u <= 1.0 + 1e-6) {
            outT.add(t);
        }
    }

    /**
     * Interpolates Z on the TIN at world (x, y) using barycentric coordinates. Returns NaN if outside TIN.
     */
    public static double interpolateZ(double worldX, double worldY, List<Triangle> triangles, TopographicSpatialIndex index) {
        List<Triangle> candidates = (index != null)
                ? index.queryTriangles(worldX, worldX, worldY, worldY)
                : triangles;
        if (candidates == null) return Double.NaN;

        for (Triangle t : candidates) {
            Point p1 = t.getP1(), p2 = t.getP2(), p3 = t.getP3();
            double dX = worldX - p3.getX();
            double dY = worldY - p3.getY();
            double dX21 = p3.getX() - p2.getX();
            double dY12 = p2.getY() - p3.getY();
            double D = dY12 * (p1.getX() - p3.getX()) + dX21 * (p1.getY() - p3.getY());
            double s = dY12 * dX + dX21 * dY;
            double tParam = (p3.getY() - p1.getY()) * dX + (p1.getX() - p3.getX()) * dY;

            if (D < 0) { s = -s; tParam = -tParam; D = -D; }

            double eps = Math.abs(D) * 1e-9;
            if (s >= -eps && tParam >= -eps && (s + tParam) <= D + eps) {
                double v1x = p2.getX() - p1.getX(), v1y = p2.getY() - p1.getY(), v1z = p2.getZ() - p1.getZ();
                double v2x = p3.getX() - p1.getX(), v2y = p3.getY() - p1.getY(), v2z = p3.getZ() - p1.getZ();
                double a = v1y * v2z - v1z * v2y;
                double b = v1z * v2x - v1x * v2z;
                double c = v1x * v2y - v1y * v2x;
                double d = -(a * p1.getX() + b * p1.getY() + c * p1.getZ());
                if (Math.abs(c) > 1e-12) return -(a * worldX + b * worldY + d) / c;
            }
        }
        return Double.NaN;
    }
}
