package org.elge.spaceup.model;

import java.time.LocalDateTime;

/**
 * Project metadata and settings.
 * 
 * @author Expert Architecture
 */
public class ProjectMetadata {
    
    private String surveyorName;
    private String coordinateSystem;
    private double scale;
    private String paperSize;
    private boolean landscape;
    private double equidistance;
    
    public ProjectMetadata() {
        this.surveyorName = "Expert TCG";
        this.coordinateSystem = "WGS84 / UTM zone 31N";
        this.scale = 500;
        this.paperSize = "A3";
        this.landscape = true;
        this.equidistance = 0.25;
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
}
