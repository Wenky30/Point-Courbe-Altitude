package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ContourSegment {
    private double x1, y1, x2, y2;
    private double z;

    public ContourSegment() {}

    public ContourSegment(double x1, double y1, double x2, double y2, double z) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.z = z;
    }

    public double getX1() { return x1; }
    public void setX1(double x1) { this.x1 = x1; }

    public double getY1() { return y1; }
    public void setY1(double y1) { this.y1 = y1; }

    public double getX2() { return x2; }
    public void setX2(double x2) { this.x2 = x2; }

    public double getY2() { return y2; }
    public void setY2(double y2) { this.y2 = y2; }

    public double getZ() { return z; }
    public void setZ(double z) { this.z = z; }
    
    @JsonIgnore
    public boolean isMajor() {
        // Une courbe est majeure si son altitude est un multiple de 5.0m
        return Math.abs(z % 5.0) < 0.001;
    }
}
