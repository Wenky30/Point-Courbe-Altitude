package org.elge.spaceup.core.export;

import org.elge.spaceup.model.Project;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/**
 * PDF Data Exporter implementation.
 * Wraps the legacy PdfExportService with the new DataExporter interface.
 * Uses Project metadata to configure the PDF export with sensible defaults.
 * 
 * @author Expert Architecture
 */
public class PdfDataExporter implements DataExporter {
    
    private org.elge.spaceup.service.PdfExportService exportService;
    
    public PdfDataExporter() {
        this.exportService = new org.elge.spaceup.service.PdfExportService();
    }
    
    @Override
    public void export(Project project, Path destination) throws ExportException {
        try {
            if (project == null || !project.isReadyForExport()) {
                throw new ExportException("Project is not ready for export. Must have contours or triangles.");
            }
            
            // Extract metadata with defaults
            var metadata = project.getMetadata();
            
            // Prepare parameters for PdfExportService.exportToPdf()
            Map<String, java.util.List<org.elge.spaceup.model.Point>> emptyGroupedLinks = new HashMap<>();
            Map<String, javafx.scene.paint.Color> linkColors = new HashMap<>();
            java.util.Set<String> closedLoops = new HashSet<>();
            java.util.List<org.elge.spaceup.model.InterpolationRecord> records = new java.util.ArrayList<>();
            
            exportService.exportToPdf(
                project.getPoints(),
                project.getContours(),
                project.getTriangles(),
                emptyGroupedLinks,
                linkColors,
                closedLoops,
                destination.toString(),
                metadata.getScale(),
                true,  // showAlt
                true,  // showDesc
                true,  // showId
                true,  // showGrid
                true,  // centerData
                true,  // showGrads
                true,  // showShading
                "Terrain",  // palette
                0.7f,  // shadingOpacity
                project.getName(),
                metadata.getSurveyorName(),
                metadata.getPaperSize(),
                metadata.isLandscape(),
                "",  // watermark
                metadata.getCoordinateSystem(),
                false,  // showInterpolationCotes
                records,
                metadata.getEquidistance(),
                false,  // showTin
                0.3f   // tinOpacity
            );
            
        } catch (ExportException e) {
            throw e;
        } catch (Exception e) {
            throw new ExportException("PDF export failed: " + e.getMessage(), e);
        }
    }
    
    @Override
    public String getFormatName() {
        return "PDF";
    }
    
    @Override
    public String getFileExtension() {
        return ".pdf";
    }
}
