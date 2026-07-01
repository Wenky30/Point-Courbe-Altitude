package org.elge.spaceup.core.export;

import java.util.HashMap;
import java.util.Map;

/**
 * Factory for creating DataExporter instances.
 * Supports multiple export formats through a registry pattern.
 * 
 * @author Expert Architecture
 */
public class ExporterFactory {
    
    private static final ExporterFactory INSTANCE = new ExporterFactory();
    
    private final Map<String, DataExporter> exporters = new HashMap<>();
    
    private ExporterFactory() {
        // Enregistrer les exporteurs disponibles
        registerExporter("dxf", new DxfDataExporter());
        registerExporter("pdf", new PdfDataExporter());
    }
    
    /**
     * Gets the singleton instance.
     */
    public static ExporterFactory getInstance() {
        return INSTANCE;
    }
    
    /**
     * Registers a new exporter for a given format.
     */
    public void registerExporter(String format, DataExporter exporter) {
        if (format == null || exporter == null) {
            throw new IllegalArgumentException("Format and exporter cannot be null");
        }
        exporters.put(format.toLowerCase(), exporter);
    }
    
    /**
     * Creates an exporter for the specified format.
     * 
     * @param format format identifier (e.g., "dxf", "pdf")
     * @return exporter instance
     * @throws IllegalArgumentException if format is not supported
     */
    public DataExporter createExporter(String format) throws IllegalArgumentException {
        if (format == null || format.trim().isEmpty()) {
            throw new IllegalArgumentException("Format cannot be null or empty");
        }
        
        DataExporter exporter = exporters.get(format.toLowerCase());
        if (exporter == null) {
            throw new IllegalArgumentException("Unsupported export format: " + format + 
                ". Available formats: " + exporters.keySet());
        }
        
        return exporter;
    }
    
    /**
     * Lists all supported formats.
     */
    public java.util.Set<String> getSupportedFormats() {
        return java.util.Collections.unmodifiableSet(exporters.keySet());
    }
    
    /**
     * Checks if a format is supported.
     */
    public boolean isFormatSupported(String format) {
        return format != null && exporters.containsKey(format.toLowerCase());
    }
}
