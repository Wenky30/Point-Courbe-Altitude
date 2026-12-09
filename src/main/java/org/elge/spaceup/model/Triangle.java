package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Triangle {
    private Point p1;
    private Point p2;
    private Point p3;

    public Triangle() {}

    public Triangle(Point p1, Point p2, Point p3) {
        this.p1 = p1;
        this.p2 = p2;
        this.p3 = p3;
    }

    public Point getP1() { return p1; }
    public void setP1(Point p1) { this.p1 = p1; }

    public Point getP2() { return p2; }
    public void setP2(Point p2) { this.p2 = p2; }

    public Point getP3() { return p3; }
    public void setP3(Point p3) { this.p3 = p3; }

    @JsonIgnore
    public List<Point> getPoints() {
        return List.of(p1, p2, p3);
    }
}
