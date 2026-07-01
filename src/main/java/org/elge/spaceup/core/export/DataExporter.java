package org.elge.spaceup.core.export;

import org.elge.spaceup.model.Project;

import java.nio.file.Path;

/**
 * Contract for all data exporters.
 * Implementations can export to DXF, PDF, GeoJSON, Database, etc.
 * 
 * @author Expert Architecture
 */
public interface DataExporter {
    
    /**
     * Exports project data to the specified destination.
     * 
     * @param project project to export
     * @param destination output file path
     * @throws ExportException if export fails
     */
    void export(Project project, Path destination) throws ExportException;
    
    /**
     * Gets the format identifier for this exporter.
     * 
     * @return format name (e.g., "DXF", "PDF", "GeoJSON")
     */
    String getFormatName();
    
    /**
     * Gets the file extension for exported files.
     * 
     * @return file extension with dot (e.g., ".dxf", ".pdf")
     */
    String getFileExtension();
}
