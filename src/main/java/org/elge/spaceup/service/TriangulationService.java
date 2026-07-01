package org.elge.spaceup.service;

import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.triangulate.DelaunayTriangulationBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class TriangulationService {

    private final GeometryFactory geometryFactory = new GeometryFactory();

    public List<Triangle> triangulate(List<Point> points) {
        DelaunayTriangulationBuilder builder = new DelaunayTriangulationBuilder();
        
        List<Coordinate> coordinates = new ArrayList<>();
        Map<String, Point> coordToPointMap = new HashMap<>();
        java.util.Locale loc = java.util.Locale.US;

        for (Point p : points) {
            Coordinate coord = p.toCoordinate();
            coordinates.add(coord);
            // Clé basée uniquement sur X et Y avec une précision de 6 décimales
            String key = String.format(loc, "%.6f,%.6f", p.getX(), p.getY());
            coordToPointMap.put(key, p);
        }
        
        builder.setSites(coordinates);
        Geometry triangleGeometries = builder.getTriangles(geometryFactory);
        
        List<Triangle> result = new ArrayList<>();
        for (int i = 0; i < triangleGeometries.getNumGeometries(); i++) {
            Geometry geom = triangleGeometries.getGeometryN(i);
            Coordinate[] coords = geom.getCoordinates();
            
            // Recherche par clé X,Y
            Point p1 = coordToPointMap.get(String.format(loc, "%.6f,%.6f", coords[0].x, coords[0].y));
            Point p2 = coordToPointMap.get(String.format(loc, "%.6f,%.6f", coords[1].x, coords[1].y));
            Point p3 = coordToPointMap.get(String.format(loc, "%.6f,%.6f", coords[2].x, coords[2].y));
            
            if (p1 != null && p2 != null && p3 != null) {
                result.add(new Triangle(p1, p2, p3));
            }
        }
        
        return result;
    }
}
