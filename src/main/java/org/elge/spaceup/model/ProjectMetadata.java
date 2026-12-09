package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Project metadata and settings.
 * 
 * @author Expert Architecture
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProjectMetadata {
    
    private String surveyorName;
    private String coordinateSystem;
    private double scale;
    private String paperSize;
    private boolean landscape;
    private double equidistance;
    private String watermark;
    private double originLat;
    private double originLon;
    private double northRotation;
    
    public ProjectMetadata() {
        this.surveyorName = "Expert TCG";
        this.coordinateSystem = "WGS84 / UTM zone 31N";
        this.scale = 500;
        this.paperSize = "A3";
        this.landscape = true;
        this.equidistance = 0.25;
        this.watermark = "";
        this.originLat = 48.8584;
        this.originLon = 2.2945;
        this.northRotation = 0.0;
    }
    
    // Getters & Setters
    public String getSurveyorName() { return surveyorName; }
    public void setSurveyorName(String surveyorName) { this.surveyorName = surveyorName; }
    
    public String getCoordinateSystem() { return coordinateSystem; }
    public void setCoordinateSystem(String coordinateSystem) { this.coordinateSystem = coordinateSystem; }
    
    public double getScale() { return scale; }
    public void setScale(double scale) { this.scale = scale; }
    
    public String getPaperSize() { return paperSize; }
    public void setPaperSize(String paperSize) { this.paperSize = paperSize; }
    
    public boolean isLandscape() { return landscape; }
    public void setLandscape(boolean landscape) { this.landscape = landscape; }
    
    public double getEquidistance() { return equidistance; }
    public void setEquidistance(double equidistance) { this.equidistance = equidistance; }

    public String getWatermark() { return watermark; }
    public void setWatermark(String watermark) { this.watermark = watermark; }

    public double getOriginLat() { return originLat; }
    public void setOriginLat(double originLat) { this.originLat = originLat; }

    public double getOriginLon() { return originLon; }
    public void setOriginLon(double originLon) { this.originLon = originLon; }

    public double getNorthRotation() { return northRotation; }
    public void setNorthRotation(double northRotation) { this.northRotation = northRotation; }
}
