package org.elge.spaceup.core.export;

/**
 * Exception thrown when data export fails.
 * 
 * @author Expert Architecture
 */
public class ExportException extends Exception {
    
    public ExportException(String message) {
        super(message);
    }
    
    public ExportException(String message, Throwable cause) {
        super(message, cause);
    }
}
