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
    private double maxTinEdgeLength;
    private String shadingPalette;
    private double shadingOpacity;
    private double tinLineOpacity;
    private boolean showShading;
    private boolean showGrid;
    private boolean showMajorContours;
    private boolean showMinorContours;
    private boolean showMajorContourLabels;
    private boolean showMinorContourLabels;
    private boolean showAltitudes;
    private boolean showDescriptions;
    private boolean showPointIds;
    private boolean useSmoothing;
    private boolean exportShowTin;
    private boolean exportShowGrid;
    private boolean exportCenterData;
    private boolean exportShowGrads;
    private boolean showBlocks;
    private boolean showDimensions;
    private String draftingStyle;
    private String clientName;
    private String planNumber;
    private String revision;
    private String cartoucheNotes;
    private boolean includePointTable;
    private boolean includeVolumeTable;
    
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
        this.maxTinEdgeLength = 0.0;
        this.shadingPalette = "Terrain";
        this.shadingOpacity = 0.7;
        this.tinLineOpacity = 0.3;
        this.showShading = true;
        this.showGrid = true;
        this.showMajorContours = true;
        this.showMinorContours = true;
        this.showMajorContourLabels = true;
        this.showMinorContourLabels = false;
        this.showAltitudes = true;
        this.showDescriptions = true;
        this.showPointIds = true;
        this.useSmoothing = false;
        this.exportShowTin = false;
        this.exportShowGrid = true;
        this.exportCenterData = true;
        this.exportShowGrads = true;
        this.showBlocks = true;
        this.showDimensions = true;
        this.draftingStyle = "STANDARD";
        this.clientName = "Maître d'Ouvrage";
        this.planNumber = "TOPO-01";
        this.revision = "A";
        this.cartoucheNotes = "";
        this.includePointTable = true;
        this.includeVolumeTable = true;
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

    public double getMaxTinEdgeLength() { return maxTinEdgeLength; }
    public void setMaxTinEdgeLength(double maxTinEdgeLength) { this.maxTinEdgeLength = maxTinEdgeLength; }

    public String getShadingPalette() { return shadingPalette; }
    public void setShadingPalette(String shadingPalette) { this.shadingPalette = shadingPalette; }

    public double getShadingOpacity() { return shadingOpacity; }
    public void setShadingOpacity(double shadingOpacity) { this.shadingOpacity = shadingOpacity; }

    public double getTinLineOpacity() { return tinLineOpacity; }
    public void setTinLineOpacity(double tinLineOpacity) { this.tinLineOpacity = tinLineOpacity; }

    public boolean isShowShading() { return showShading; }
    public void setShowShading(boolean showShading) { this.showShading = showShading; }

    public boolean isShowGrid() { return showGrid; }
    public void setShowGrid(boolean showGrid) { this.showGrid = showGrid; }

    public boolean isShowMajorContours() { return showMajorContours; }
    public void setShowMajorContours(boolean showMajorContours) { this.showMajorContours = showMajorContours; }

    public boolean isShowMinorContours() { return showMinorContours; }
    public void setShowMinorContours(boolean showMinorContours) { this.showMinorContours = showMinorContours; }

    public boolean isShowMajorContourLabels() { return showMajorContourLabels; }
    public void setShowMajorContourLabels(boolean showMajorContourLabels) { this.showMajorContourLabels = showMajorContourLabels; }

    public boolean isShowMinorContourLabels() { return showMinorContourLabels; }
    public void setShowMinorContourLabels(boolean showMinorContourLabels) { this.showMinorContourLabels = showMinorContourLabels; }

    public boolean isShowAltitudes() { return showAltitudes; }
    public void setShowAltitudes(boolean showAltitudes) { this.showAltitudes = showAltitudes; }

    public boolean isShowDescriptions() { return showDescriptions; }
    public void setShowDescriptions(boolean showDescriptions) { this.showDescriptions = showDescriptions; }

    public boolean isShowPointIds() { return showPointIds; }
    public void setShowPointIds(boolean showPointIds) { this.showPointIds = showPointIds; }

    public boolean isUseSmoothing() { return useSmoothing; }
    public void setUseSmoothing(boolean useSmoothing) { this.useSmoothing = useSmoothing; }

    public boolean isExportShowTin() { return exportShowTin; }
    public void setExportShowTin(boolean exportShowTin) { this.exportShowTin = exportShowTin; }

    public boolean isExportShowGrid() { return exportShowGrid; }
    public void setExportShowGrid(boolean exportShowGrid) { this.exportShowGrid = exportShowGrid; }

    public boolean isExportCenterData() { return exportCenterData; }
    public void setExportCenterData(boolean exportCenterData) { this.exportCenterData = exportCenterData; }

    public boolean isExportShowGrads() { return exportShowGrads; }
    public void setExportShowGrads(boolean exportShowGrads) { this.exportShowGrads = exportShowGrads; }

    public boolean isShowBlocks() { return showBlocks; }
    public void setShowBlocks(boolean showBlocks) { this.showBlocks = showBlocks; }

    public boolean isShowDimensions() { return showDimensions; }
    public void setShowDimensions(boolean showDimensions) { this.showDimensions = showDimensions; }

    public String getDraftingStyle() { return draftingStyle; }
    public void setDraftingStyle(String draftingStyle) { this.draftingStyle = draftingStyle; }

    public String getClientName() { return clientName; }
    public void setClientName(String clientName) { this.clientName = clientName; }

    public String getPlanNumber() { return planNumber; }
    public void setPlanNumber(String planNumber) { this.planNumber = planNumber; }

    public String getRevision() { return revision; }
    public void setRevision(String revision) { this.revision = revision; }

    public String getCartoucheNotes() { return cartoucheNotes; }
    public void setCartoucheNotes(String cartoucheNotes) { this.cartoucheNotes = cartoucheNotes; }

    public boolean isIncludePointTable() { return includePointTable; }
    public void setIncludePointTable(boolean includePointTable) { this.includePointTable = includePointTable; }

    public boolean isIncludeVolumeTable() { return includeVolumeTable; }
    public void setIncludeVolumeTable(boolean includeVolumeTable) { this.includeVolumeTable = includeVolumeTable; }
}
