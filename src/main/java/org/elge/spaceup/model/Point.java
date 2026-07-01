package org.elge.spaceup.model;

import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class Point {
    // Setters
    // Getters
    private String id;
    private double x;
    private double y;
    private double z;
    private String description;

    public Point() {}

    public Point(String id, double x, double y, double z, String description) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.description = description;
    }

    public static PointBuilder builder() {
        return new PointBuilder();
    }

    public static class PointBuilder {
        private String id;
        private double x, y, z;
        private String description;
        public PointBuilder id(String id) { this.id = id; return this; }
        public PointBuilder x(double x) { this.x = x; return this; }
        public PointBuilder y(double y) { this.y = y; return this; }
        public PointBuilder z(double z) { this.z = z; return this; }
        public PointBuilder description(String desc) { this.description = desc; return this; }
        public Point build() { return new Point(id, x, y, z, description); }
    }

    /**
     * Returns a JTS Coordinate for geometric calculations.
     * @return org.locationtech.jts.geom.Coordinate
     */
    public org.locationtech.jts.geom.Coordinate toCoordinate() {
        return new org.locationtech.jts.geom.Coordinate(x, y, z);
    }
}
