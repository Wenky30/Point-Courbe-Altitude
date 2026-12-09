package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public class InterpolationRecord {
    private final String p1Id, p2Id;
    private final String desc1, desc2;
    private final double x1, y1, z1;
    private final double x2, y2, z2;
    private final double zContour;
    private final Double distFromP1; 
    private final double totalDist;
    private final String status; 
    private final Double interX, interY; // Coordonnées de l'intersection

    @JsonCreator
    public InterpolationRecord(
            @JsonProperty("p1Id") String p1Id,
            @JsonProperty("p2Id") String p2Id,
            @JsonProperty("desc1") String desc1,
            @JsonProperty("desc2") String desc2,
            @JsonProperty("x1") double x1,
            @JsonProperty("y1") double y1,
            @JsonProperty("z1") double z1,
            @JsonProperty("x2") double x2,
            @JsonProperty("y2") double y2,
            @JsonProperty("z2") double z2,
            @JsonProperty("zContour") double zContour,
            @JsonProperty("distFromP1") Double distFromP1,
            @JsonProperty("totalDist") double totalDist,
            @JsonProperty("status") String status,
            @JsonProperty("interX") Double interX,
            @JsonProperty("interY") Double interY) {
        this.p1Id = p1Id; this.p2Id = p2Id;
        this.desc1 = desc1; this.desc2 = desc2;
        this.x1 = x1; this.y1 = y1; this.z1 = z1;
        this.x2 = x2; this.y2 = y2; this.z2 = z2;
        this.zContour = zContour;
        this.distFromP1 = distFromP1;
        this.totalDist = totalDist;
        this.status = status;
        this.interX = interX;
        this.interY = interY;
    }

    public static String getCsvHeader() {
        return "SEGMENT;Z_DEPART;Z_ARRIVEE;ALTITUDE_TESTEE;ETAT_PASSAGE;DISTANCE_HORIZONTALE_A_REPORTER;LONGUEUR_SEGMENT_HORIZ";
    }

    public String toCsvRow() {
        java.util.Locale fr = java.util.Locale.FRANCE;
        String distStr = (distFromP1 != null) ? String.format(fr, "%.3f", distFromP1) : "---";
        return String.format(fr, "%s-%s;%.3f;%.3f;%.2f;%s;%s;%.3f",
                p1Id, p2Id, z1, z2, zContour, status, distStr, totalDist);
    }

    @JsonIgnore
    public String getEdgeId() { return p1Id + "-" + p2Id; }
    public double getzContour() { return zContour; }
    public double getZ1() { return z1; }
    public double getZ2() { return z2; }
    public Double getDistFromP1() { return distFromP1; }
    public String getStatus() { return status; }
    public String getDesc1() { return desc1; }
    public String getDesc2() { return desc2; }
    public double getTotalDist() { return totalDist; }
    public String getP1Id() { return p1Id; }
    public String getP2Id() { return p2Id; }
    public double getX1() { return x1; }
    public double getY1() { return y1; }
    public double getX2() { return x2; }
    public double getY2() { return y2; }
    public Double getInterX() { return interX; }
    public Double getInterY() { return interY; }
}
