package org.elge.spaceup.core.export;

import org.elge.spaceup.core.PointSearchFilter;
import org.elge.spaceup.model.InterpolationRecord;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Project;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PDF Data Exporter implementation.
 * Wraps the PdfExportService with the DataExporter interface.
 * Uses Project metadata, links, and interpolation records.
 * 
 * @author Expert Architecture
 */
public class PdfDataExporter implements DataExporter {
    
    private final org.elge.spaceup.service.PdfExportService exportService;
    
    public PdfDataExporter() {
        this.exportService = new org.elge.spaceup.service.PdfExportService();
    }
    
    @Override
    public void export(Project project, Path destination) throws ExportException {
        try {
            if (project == null || !project.isReadyForExport()) {
                throw new ExportException("Project is not ready for export. Must have contours or triangles.");
            }
            
            var metadata = project.getMetadata();
            Map<String, List<Point>> groupedLinks = PointSearchFilter.groupByDescription(project.getPoints());
            Map<String, javafx.scene.paint.Color> linkColors = new HashMap<>();
            if (project.getLinkColorHexMap() != null) {
                project.getLinkColorHexMap().forEach((k, hex) -> {
                    try {
                        linkColors.put(k, javafx.scene.paint.Color.web(hex));
                    } catch (Exception ignored) {}
                });
            }
            Set<String> closedLoops = project.getClosedLoops();
            List<InterpolationRecord> records = project.getInterpolations();
            String watermark = metadata.getWatermark() != null ? metadata.getWatermark() : "";
            
            exportService.exportToPdf(
                project.getPoints(),
                project.getContours(),
                project.getTriangles(),
                groupedLinks,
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
                watermark,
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
