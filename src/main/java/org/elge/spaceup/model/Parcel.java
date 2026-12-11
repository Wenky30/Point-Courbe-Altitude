package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.elge.spaceup.service.TerrainAnalysisService;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Closed cadastral/topographic parcel polygon with verified 2D area and 2D/3D perimeter.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Parcel {

    private String id;
    private String name;
    private List<Point> vertices;
    private String colorHex;

    public Parcel() {
        this("Parcelle", new ArrayList<>(), "#10b981");
    }

    public Parcel(String name, List<Point> vertices) {
        this(name, vertices, "#10b981");
    }

    public Parcel(String name, List<Point> vertices, String colorHex) {
        this.id = UUID.randomUUID().toString();
        this.name = (name == null || name.isBlank()) ? "Parcelle" : name.trim();
        this.vertices = vertices != null ? new ArrayList<>(vertices) : new ArrayList<>();
        this.colorHex = (colorHex == null || colorHex.isBlank()) ? "#10b981" : colorHex;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public List<Point> getVertices() { return vertices != null ? new ArrayList<>(vertices) : new ArrayList<>(); }
    public void setVertices(List<Point> vertices) {
        this.vertices = vertices != null ? new ArrayList<>(vertices) : new ArrayList<>();
    }

    public String getColorHex() { return colorHex; }
    public void setColorHex(String colorHex) {
        this.colorHex = (colorHex == null || colorHex.isBlank()) ? "#10b981" : colorHex;
    }

    @JsonIgnore
    public TerrainAnalysisService.PolygonMetrics computeMetrics() {
        return TerrainAnalysisService.computePolygonMetrics(vertices);
    }

    @JsonIgnore
    public double[] getCentroid2D() {
        if (vertices == null || vertices.isEmpty()) return new double[]{0.0, 0.0};
        double sx = 0.0, sy = 0.0;
        for (Point p : vertices) {
            sx += p.getX();
            sy += p.getY();
        }
        return new double[]{sx / vertices.size(), sy / vertices.size()};
    }
}
