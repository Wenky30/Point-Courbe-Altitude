package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Named topographic alignment axis with stationing (chaînage / PK) interval.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AlignmentAxis {

    private String id;
    private String name;
    private List<Point> vertices;
    private double chainageIntervalM;
    private String colorHex;

    public AlignmentAxis() {
        this("Axe", new ArrayList<>(), 20.0, "#7c3aed");
    }

    public AlignmentAxis(String name, List<Point> vertices) {
        this(name, vertices, 20.0, "#7c3aed");
    }

    public AlignmentAxis(String name, List<Point> vertices, double chainageIntervalM, String colorHex) {
        this.id = UUID.randomUUID().toString();
        this.name = (name == null || name.isBlank()) ? "Axe" : name.trim();
        this.vertices = vertices != null ? new ArrayList<>(vertices) : new ArrayList<>();
        this.chainageIntervalM = chainageIntervalM > 0 ? chainageIntervalM : 20.0;
        this.colorHex = (colorHex == null || colorHex.isBlank()) ? "#7c3aed" : colorHex;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public List<Point> getVertices() { return vertices != null ? new ArrayList<>(vertices) : new ArrayList<>(); }
    public void setVertices(List<Point> vertices) {
        this.vertices = vertices != null ? new ArrayList<>(vertices) : new ArrayList<>();
    }

    public double getChainageIntervalM() { return chainageIntervalM; }
    public void setChainageIntervalM(double chainageIntervalM) {
        this.chainageIntervalM = chainageIntervalM > 0 ? chainageIntervalM : 20.0;
    }

    public String getColorHex() { return colorHex; }
    public void setColorHex(String colorHex) {
        this.colorHex = (colorHex == null || colorHex.isBlank()) ? "#7c3aed" : colorHex;
    }

    @JsonIgnore
    public double getTotalLength2D() {
        if (vertices == null || vertices.size() < 2) return 0.0;
        double sum = 0.0;
        for (int i = 1; i < vertices.size(); i++) {
            Point a = vertices.get(i - 1);
            Point b = vertices.get(i);
            sum += Math.hypot(b.getX() - a.getX(), b.getY() - a.getY());
        }
        return sum;
    }
}
