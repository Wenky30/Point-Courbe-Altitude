package org.elge.spaceup.service;

import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.model.InterpolationRecord;

import java.util.ArrayList;
import java.util.List;

public class ContourService {

    private List<InterpolationRecord> lastInterpolations = new ArrayList<>();
    private java.util.Set<String> processedEdges = new java.util.HashSet<>();

    public List<ContourSegment> generateContours(List<Triangle> triangles, java.util.Map<String, List<Point>> manualLinks, double interval) {
        if (interval <= 0) {
            throw new IllegalArgumentException("L'équidistance doit être strictement positive.");
        }
        lastInterpolations.clear();
        processedEdges.clear();
        List<ContourSegment> segments = new ArrayList<>();
        
        boolean noTriangles = (triangles == null || triangles.isEmpty());
        boolean noLinks = (manualLinks == null || manualLinks.isEmpty());
        if (noTriangles && noLinks) return segments;

        double minZ = Double.POSITIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;

        // Calcul du min/max global
        if (!noTriangles) {
            for (Triangle t : triangles) {
                for (Point p : t.getPoints()) {
                    minZ = Math.min(minZ, p.getZ());
                    maxZ = Math.max(maxZ, p.getZ());
                }
            }
        }
        if (!noLinks) {
            for (List<Point> link : manualLinks.values()) {
                for (Point p : link) {
                    minZ = Math.min(minZ, p.getZ());
                    maxZ = Math.max(maxZ, p.getZ());
                }
            }
        }
        if (!Double.isFinite(minZ) || !Double.isFinite(maxZ)) return segments;

        double startZ = Math.ceil(minZ / interval) * interval;

        // 1. Enregistrement des arêtes de triangles
        if (!noTriangles) {
            for (Triangle t : triangles) {
                recordEdgeCalculations(t.getP1(), t.getP2(), startZ, maxZ, interval);
                recordEdgeCalculations(t.getP2(), t.getP3(), startZ, maxZ, interval);
                recordEdgeCalculations(t.getP3(), t.getP1(), startZ, maxZ, interval);
            }
        }

        // 2. Enregistrement des liaisons manuelles
        if (!noLinks) {
            for (List<Point> link : manualLinks.values()) {
                for (int i = 0; i < link.size() - 1; i++) {
                    recordEdgeCalculations(link.get(i), link.get(i+1), startZ, maxZ, interval);
                }
            }
        }

        if (!noTriangles) {
            for (double z = startZ; z <= maxZ + (interval * 0.01); z += interval) {
                for (Triangle t : triangles) {
                    ContourSegment segment = interpolateTriangle(t, z);
                    if (segment != null) {
                        segments.add(segment);
                    }
                }
            }
        }
        return segments;
    }

    private void recordEdgeCalculations(Point p1, Point p2, double startZ, double maxZ, double interval) {
        // Identification par coordonnées ultra-précise pour éviter toute collision
        java.util.Locale loc = java.util.Locale.US;
        String p1Key = String.format(loc, "%.6f,%.6f,%.6f", p1.getX(), p1.getY(), p1.getZ());
        String p2Key = String.format(loc, "%.6f,%.6f,%.6f", p2.getX(), p2.getY(), p2.getZ());
        String edgeId = p1Key.compareTo(p2Key) < 0 ? p1Key + "|" + p2Key : p2Key + "|" + p1Key;
        
        if (processedEdges.contains(edgeId)) return;
        processedEdges.add(edgeId);

        String idA = (p1.getId() == null || p1.getId().trim().isEmpty()) ? "P?" : p1.getId();
        String idB = (p2.getId() == null || p2.getId().trim().isEmpty()) ? "P?" : p2.getId();

        double dx = p2.getX() - p1.getX();
        double dy = p2.getY() - p1.getY();
        double segLen = Math.sqrt(dx*dx + dy*dy);

        // Déterminer quel point est le bas (station de référence)
        Point lowPt = p1.getZ() <= p2.getZ() ? p1 : p2;
        Point highPt = p1.getZ() <= p2.getZ() ? p2 : p1;
        double zMin = lowPt.getZ();
        double zMax = highPt.getZ();

        for (double z = startZ; z <= maxZ + (interval * 0.01); z += interval) {
            boolean passes = (z >= zMin - (interval * 0.001) && z <= zMax + (interval * 0.001));
            Double distFromLow = null;
            Double interX = null, interY = null;
            String status = "❌ HORS LIMITES";
            
            if (passes) {
                double diffZ = highPt.getZ() - lowPt.getZ();
                if (Math.abs(diffZ) > 1e-9) {
                    double t = (z - lowPt.getZ()) / diffZ;
                    distFromLow = t * segLen;
                    interX = lowPt.getX() + t * (highPt.getX() - lowPt.getX());
                    interY = lowPt.getY() + t * (highPt.getY() - lowPt.getY());
                    status = "✅ PASSANT";
                }
            }
            
            // On stocke toujours avec lowPt en P1 pour la cohérence du rapport "Bas -> Haut"
            lastInterpolations.add(new InterpolationRecord(
                lowPt.getId(), highPt.getId(), lowPt.getDescription(), highPt.getDescription(), 
                lowPt.getX(), lowPt.getY(), lowPt.getZ(), 
                highPt.getX(), highPt.getY(), highPt.getZ(), 
                z, distFromLow, segLen, status,
                interX, interY
            ));
        }
    }

    public List<InterpolationRecord> getLastInterpolations() {
        return lastInterpolations;
    }

    private ContourSegment interpolateTriangle(Triangle t, double z) {
        Point p1 = t.getP1();
        Point p2 = t.getP2();
        Point p3 = t.getP3();

        List<double[]> intersections = new ArrayList<>();

        // Utilisation d'une petite marge pour la stabilité numérique
        double eps = 1e-10;

        checkAndAddIntersection(p1, p2, z, intersections, eps);
        checkAndAddIntersection(p2, p3, z, intersections, eps);
        checkAndAddIntersection(p3, p1, z, intersections, eps);

        if (intersections.size() >= 2) {
            double[] start = intersections.get(0);
            double[] end = intersections.get(1);
            
            // Éviter les segments de longueur nulle qui polluent le dessin
            double d2 = Math.pow(start[0] - end[0], 2) + Math.pow(start[1] - end[1], 2);
            if (d2 > 1e-12) {
                return new ContourSegment(start[0], start[1], end[0], end[1], z);
            }
        }

        return null;
    }

    private void checkAndAddIntersection(Point p1, Point p2, double z, List<double[]> intersections, double eps) {
        double z1 = p1.getZ();
        double z2 = p2.getZ();

        // On vérifie si l'arête traverse le niveau z
        // On utilise < z et >= z pour s'assurer qu'un sommet n'est compté qu'une fois 
        // par l'un des segments qui y aboutissent.
        if ((z1 < z && z2 >= z) || (z2 < z && z1 >= z)) {
            double diffZ = z2 - z1;
            if (Math.abs(diffZ) < eps) return;

            double t = (z - z1) / diffZ;
            double x = p1.getX() + t * (p2.getX() - p1.getX());
            double y = p1.getY() + t * (p2.getY() - p1.getY());
            
            // Éviter les doublons de points (souvent aux sommets)
            for (double[] inter : intersections) {
                if (Math.abs(inter[0] - x) < 1e-7 && Math.abs(inter[1] - y) < 1e-7) return;
            }
            
            intersections.add(new double[]{x, y});
        }
    }
}
