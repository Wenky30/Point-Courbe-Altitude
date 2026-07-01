package org.elge.spaceup.core.repository;

/**
 * Exception thrown when repository operations fail.
 * 
 * @author Expert Architecture
 */
public class RepositoryException extends Exception {
    
    public RepositoryException(String message) {
        super(message);
    }
    
    public RepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
