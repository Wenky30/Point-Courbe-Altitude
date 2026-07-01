package org.elge.spaceup.core.export;

import org.elge.spaceup.model.Project;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * DXF Data Exporter implementation.
 * Wraps the legacy ExportService with the new DataExporter interface.
 * 
 * @author Expert Architecture
 */
public class DxfDataExporter implements DataExporter {
    
    private org.elge.spaceup.service.ExportService exportService;
    
    public DxfDataExporter() {
        this.exportService = new org.elge.spaceup.service.ExportService();
    }
    
    @Override
    public void export(Project project, Path destination) throws ExportException {
        try {
            if (project == null || !project.isReadyForExport()) {
                throw new ExportException("Project is not ready for export. Must have contours or triangles.");
            }
            
            // Déléguer au service existant avec les paramètres corrects
            // ExportService.export(List<Point>, List<ContourSegment>, Map<String, List<Point>>, String)
            Map<String, java.util.List<org.elge.spaceup.model.Point>> emptyGroupedLinks = new HashMap<>();
            exportService.export(
                project.getPoints(),
                project.getContours(),
                emptyGroupedLinks,
                destination.toString()
            );
            
        } catch (ExportException e) {
            throw e;
        } catch (Exception e) {
            throw new ExportException("DXF export failed: " + e.getMessage(), e);
        }
    }
    
    @Override
    public String getFormatName() {
        return "DXF";
    }
    
    @Override
    public String getFileExtension() {
        return ".dxf";
    }
}
