package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

/**
 * Configuration of an individual CAD Paper Space Layout tab (e.g. Layout1, Layout2).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class LayoutSheetConfig {

    private String id;
    private String name;
    private String paperSize;
    private boolean landscape;
    private double scale;
    private String clientName;
    private String planNumber;
    private String revision;
    private String notes;
    private String draftingStyle;
    private boolean showBlocks;
    private boolean showDimensions;
    private boolean includePointTable;
    private boolean includeVolumeTable;
    private boolean showGrid;
    private boolean showTin;

    // --- AutoCAD Paper Space Viewport (Fenêtre de présentation MVIEW) ---
    private double viewportX;
    private double viewportY;
    private double viewportW;
    private double viewportH;
    private Double viewportCenterX;
    private Double viewportCenterY;
    private double viewportRotationDeg;
    private boolean viewportLocked;

    // --- Paper Space layer & drafting controls ---
    private boolean showShading;
    private boolean showContours;
    private boolean showPointLabels;
    private boolean showBreaklines;
    private boolean showAxesAndParcels;
    private boolean showNorthArrow;
    private boolean showScaleBar;
    private boolean showLegend;

    public LayoutSheetConfig() {
        this("Layout1", "A3", true, 500.0, "TOPO-01");
    }

    public LayoutSheetConfig(String name, String paperSize, boolean landscape, double scale, String planNumber) {
        this.id = UUID.randomUUID().toString();
        this.name = (name == null || name.isBlank()) ? "Layout1" : name.trim();
        this.paperSize = (paperSize == null || paperSize.isBlank()) ? "A3" : paperSize;
        this.landscape = landscape;
        this.scale = scale > 0 ? scale : 500.0;
        this.clientName = "Maître d'Ouvrage";
        this.planNumber = (planNumber == null || planNumber.isBlank()) ? "TOPO-01" : planNumber;
        this.revision = "A";
        this.notes = "";
        this.draftingStyle = DraftingStyle.STANDARD.name();
        this.showBlocks = true;
        this.showDimensions = true;
        this.includePointTable = true;
        this.includeVolumeTable = true;
        this.showGrid = true;
        this.showTin = false;

        this.viewportX = 0.045;
        this.viewportY = 0.055;
        this.viewportW = 0.910;
        this.viewportH = 0.690;
        this.viewportCenterX = null;
        this.viewportCenterY = null;
        this.viewportRotationDeg = 0.0;
        this.viewportLocked = false;

        this.showShading = true;
        this.showContours = true;
        this.showPointLabels = true;
        this.showBreaklines = true;
        this.showAxesAndParcels = true;
        this.showNorthArrow = true;
        this.showScaleBar = true;
        this.showLegend = true;
    }

    public double getPaperWidthMm() {
        double w = switch (paperSize != null ? paperSize.toUpperCase() : "A3") {
            case "A1" -> 594.0;
            case "A2" -> 420.0;
            case "A4" -> 210.0;
            default -> 297.0;
        };
        double h = switch (paperSize != null ? paperSize.toUpperCase() : "A3") {
            case "A1" -> 841.0;
            case "A2" -> 594.0;
            case "A4" -> 297.0;
            default -> 420.0;
        };
        return landscape ? Math.max(w, h) : Math.min(w, h);
    }

    public double getPaperHeightMm() {
        double w = switch (paperSize != null ? paperSize.toUpperCase() : "A3") {
            case "A1" -> 594.0;
            case "A2" -> 420.0;
            case "A4" -> 210.0;
            default -> 297.0;
        };
        double h = switch (paperSize != null ? paperSize.toUpperCase() : "A3") {
            case "A1" -> 841.0;
            case "A2" -> 594.0;
            case "A4" -> 297.0;
            default -> 420.0;
        };
        return landscape ? Math.min(w, h) : Math.max(w, h);
    }

    public LayoutSheetConfig copy(String newName, String newPlanNumber) {
        LayoutSheetConfig c = new LayoutSheetConfig(newName, paperSize, landscape, scale, newPlanNumber);
        c.clientName = clientName;
        c.revision = revision;
        c.notes = notes;
        c.draftingStyle = draftingStyle;
        c.showBlocks = showBlocks;
        c.showDimensions = showDimensions;
        c.includePointTable = includePointTable;
        c.includeVolumeTable = includeVolumeTable;
        c.showGrid = showGrid;
        c.showTin = showTin;
        c.viewportX = viewportX;
        c.viewportY = viewportY;
        c.viewportW = viewportW;
        c.viewportH = viewportH;
        c.viewportCenterX = viewportCenterX;
        c.viewportCenterY = viewportCenterY;
        c.viewportRotationDeg = viewportRotationDeg;
        c.viewportLocked = viewportLocked;
        c.showShading = showShading;
        c.showContours = showContours;
        c.showPointLabels = showPointLabels;
        c.showBreaklines = showBreaklines;
        c.showAxesAndParcels = showAxesAndParcels;
        c.showNorthArrow = showNorthArrow;
        c.showScaleBar = showScaleBar;
        c.showLegend = showLegend;
        return c;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getPaperSize() { return paperSize; }
    public void setPaperSize(String paperSize) { this.paperSize = paperSize; }

    public boolean isLandscape() { return landscape; }
    public void setLandscape(boolean landscape) { this.landscape = landscape; }

    public double getScale() { return scale; }
    public void setScale(double scale) { this.scale = scale > 0 ? scale : 500.0; }

    public String getClientName() { return clientName; }
    public void setClientName(String clientName) { this.clientName = clientName; }

    public String getPlanNumber() { return planNumber; }
    public void setPlanNumber(String planNumber) { this.planNumber = planNumber; }

    public String getRevision() { return revision; }
    public void setRevision(String revision) { this.revision = revision; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public String getDraftingStyle() { return draftingStyle; }
    public void setDraftingStyle(String draftingStyle) { this.draftingStyle = draftingStyle; }

    public boolean isShowBlocks() { return showBlocks; }
    public void setShowBlocks(boolean showBlocks) { this.showBlocks = showBlocks; }

    public boolean isShowDimensions() { return showDimensions; }
    public void setShowDimensions(boolean showDimensions) { this.showDimensions = showDimensions; }

    public boolean isIncludePointTable() { return includePointTable; }
    public void setIncludePointTable(boolean includePointTable) { this.includePointTable = includePointTable; }

    public boolean isIncludeVolumeTable() { return includeVolumeTable; }
    public void setIncludeVolumeTable(boolean includeVolumeTable) { this.includeVolumeTable = includeVolumeTable; }

    public boolean isShowGrid() { return showGrid; }
    public void setShowGrid(boolean showGrid) { this.showGrid = showGrid; }

    public boolean isShowTin() { return showTin; }
    public void setShowTin(boolean showTin) { this.showTin = showTin; }

    public double getViewportX() { return viewportX; }
    public void setViewportX(double viewportX) { this.viewportX = Math.max(0.02, Math.min(0.85, viewportX)); }

    public double getViewportY() { return viewportY; }
    public void setViewportY(double viewportY) { this.viewportY = Math.max(0.02, Math.min(0.85, viewportY)); }

    public double getViewportW() { return viewportW; }
    public void setViewportW(double viewportW) { this.viewportW = Math.max(0.15, Math.min(0.95, viewportW)); }

    public double getViewportH() { return viewportH; }
    public void setViewportH(double viewportH) { this.viewportH = Math.max(0.15, Math.min(0.92, viewportH)); }

    public Double getViewportCenterX() { return viewportCenterX; }
    public void setViewportCenterX(Double viewportCenterX) { this.viewportCenterX = viewportCenterX; }

    public Double getViewportCenterY() { return viewportCenterY; }
    public void setViewportCenterY(Double viewportCenterY) { this.viewportCenterY = viewportCenterY; }

    public double getViewportRotationDeg() { return viewportRotationDeg; }
    public void setViewportRotationDeg(double viewportRotationDeg) { this.viewportRotationDeg = viewportRotationDeg; }

    public boolean isViewportLocked() { return viewportLocked; }
    public void setViewportLocked(boolean viewportLocked) { this.viewportLocked = viewportLocked; }

    public boolean isShowShading() { return showShading; }
    public void setShowShading(boolean showShading) { this.showShading = showShading; }

    public boolean isShowContours() { return showContours; }
    public void setShowContours(boolean showContours) { this.showContours = showContours; }

    public boolean isShowPointLabels() { return showPointLabels; }
    public void setShowPointLabels(boolean showPointLabels) { this.showPointLabels = showPointLabels; }

    public boolean isShowBreaklines() { return showBreaklines; }
    public void setShowBreaklines(boolean showBreaklines) { this.showBreaklines = showBreaklines; }

    public boolean isShowAxesAndParcels() { return showAxesAndParcels; }
    public void setShowAxesAndParcels(boolean showAxesAndParcels) { this.showAxesAndParcels = showAxesAndParcels; }

    public boolean isShowNorthArrow() { return showNorthArrow; }
    public void setShowNorthArrow(boolean showNorthArrow) { this.showNorthArrow = showNorthArrow; }

    public boolean isShowScaleBar() { return showScaleBar; }
    public void setShowScaleBar(boolean showScaleBar) { this.showScaleBar = showScaleBar; }

    public boolean isShowLegend() { return showLegend; }
    public void setShowLegend(boolean showLegend) { this.showLegend = showLegend; }
}
