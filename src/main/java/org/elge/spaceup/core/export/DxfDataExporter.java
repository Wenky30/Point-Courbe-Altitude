package org.elge.spaceup.core.export;

import org.elge.spaceup.core.PointSearchFilter;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Project;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * DXF Data Exporter implementation.
 * Wraps ExportService with the DataExporter interface.
 * 
 * @author Expert Architecture
 */
public class DxfDataExporter implements DataExporter {
    
    private final org.elge.spaceup.service.ExportService exportService;
    
    public DxfDataExporter() {
        this.exportService = new org.elge.spaceup.service.ExportService();
    }
    
    @Override
    public void export(Project project, Path destination) throws ExportException {
        try {
            if (project == null || !project.isReadyForExport()) {
                throw new ExportException("Project is not ready for export. Must have contours or triangles.");
            }
            
            Map<String, List<Point>> groupedLinks = PointSearchFilter.groupByDescription(project.getPoints());
            java.util.List<List<Point>> allBreaklines = new java.util.ArrayList<>(project.getCustomBreaklines());
            if (project.getBreaklineDescriptions() != null) {
                for (String desc : project.getBreaklineDescriptions()) {
                    List<Point> pts = groupedLinks.get(desc);
                    if (pts != null && pts.size() >= 2) {
                        allBreaklines.add(pts);
                    }
                }
            }
            exportService.export(
                project.getPoints(),
                project.getContours(),
                project.getTriangles(),
                groupedLinks,
                project.getClosedLoops(),
                allBreaklines,
                project.getAxes(),
                project.getParcels(),
                project.getDimensions(),
                false,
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
