package org.elge.spaceup.core.reader;

import org.elge.spaceup.model.Point;

import java.io.IOException;
import java.util.List;

/**
 * Contract for all data readers.
 * Implementations can support CSV, Excel, GeoJSON, Database, etc.
 * 
 * @author Expert Architecture
 */
public interface DataReader {
    
    /**
     * Reads points from the specified source.
     * 
     * @param source file path, URL, or connection string
     * @return list of Points read from source
     * @throws IOException if reading fails
     */
    List<Point> read(String source) throws IOException;
    
    /**
     * Checks if this reader supports the given format.
     * 
     * @param format format identifier (e.g., "csv", "xlsx", "geojson")
     * @return true if this reader can handle this format
     */
    boolean supports(String format);
    
    /**
     * Gets the format identifier for this reader.
     * 
     * @return format name (e.g., "CSV", "Excel", "GeoJSON")
     */
    String getFormatName();
}
