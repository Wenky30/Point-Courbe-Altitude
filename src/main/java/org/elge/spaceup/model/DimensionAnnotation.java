package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Locale;
import java.util.UUID;

/**
 * Persistent CAD dimension annotation (cotation) between two 3D topographic points.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class DimensionAnnotation {

    private String id;
    private String label;
    private double x1;
    private double y1;
    private double z1;
    private double x2;
    private double y2;
    private double z2;
    private double offsetM;
    private String colorHex;

    public DimensionAnnotation() {
        this("", 0, 0, 0, 0, 0, 0, 0.0, "#e11d48");
    }

    public DimensionAnnotation(
            String label,
            double x1, double y1, double z1,
            double x2, double y2, double z2) {
        this(label, x1, y1, z1, x2, y2, z2, 0.0, "#e11d48");
    }

    public DimensionAnnotation(
            String label,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double offsetM,
            String colorHex) {
        this.id = UUID.randomUUID().toString();
        this.label = label != null ? label : "";
        this.x1 = x1;
        this.y1 = y1;
        this.z1 = z1;
        this.x2 = x2;
        this.y2 = y2;
        this.z2 = z2;
        this.offsetM = offsetM;
        this.colorHex = (colorHex == null || colorHex.isBlank()) ? "#e11d48" : colorHex;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public double getX1() { return x1; }
    public void setX1(double x1) { this.x1 = x1; }

    public double getY1() { return y1; }
    public void setY1(double y1) { this.y1 = y1; }

    public double getZ1() { return z1; }
    public void setZ1(double z1) { this.z1 = z1; }

    public double getX2() { return x2; }
    public void setX2(double x2) { this.x2 = x2; }

    public double getY2() { return y2; }
    public void setY2(double y2) { this.y2 = y2; }

    public double getZ2() { return z2; }
    public void setZ2(double z2) { this.z2 = z2; }

    public double getOffsetM() { return offsetM; }
    public void setOffsetM(double offsetM) { this.offsetM = offsetM; }

    public String getColorHex() { return colorHex; }
    public void setColorHex(String colorHex) {
        this.colorHex = (colorHex == null || colorHex.isBlank()) ? "#e11d48" : colorHex;
    }

    @JsonIgnore
    public double getDistance2D() {
        return Math.hypot(x2 - x1, y2 - y1);
    }

    @JsonIgnore
    public double getDistance3D() {
        return Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1));
    }

    @JsonIgnore
    public double getDeltaZ() {
        return z2 - z1;
    }

    @JsonIgnore
    public double getSlopePercent() {
        double d2 = getDistance2D();
        return d2 > 1e-9 ? (Math.abs(getDeltaZ()) / d2) * 100.0 : 0.0;
    }

    @JsonIgnore
    public String getFormattedText() {
        String custom = (label != null && !label.isBlank()) ? (label.trim() + " : ") : "";
        return String.format(Locale.US, "%s%.2fm (dZ %+.2fm)", custom, getDistance2D(), getDeltaZ());
    }
}
