package org.elge.spaceup.core.processor;

/**
 * Exception thrown when data processing fails.
 * 
 * @author Expert Architecture
 */
public class ProcessingException extends Exception {
    
    public ProcessingException(String message) {
        super(message);
    }
    
    public ProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
