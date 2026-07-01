package org.elge.spaceup.core.repository;

import java.util.HashMap;
import java.util.Map;

/**
 * Factory for creating Repository instances.
 * Manages different repository implementations by type.
 * 
 * Strategies:
 * - MEMORY: Fast, session storage (default)
 * - FILE: Persistent, JSON-based
 * - DATABASE: Future extension
 * 
 * @author Expert Architecture
 */
public class RepositoryFactory {
    
    private static final RepositoryFactory INSTANCE = new RepositoryFactory();
    
    public enum RepositoryType {
        MEMORY("memory", "In-memory session storage"),
        FILE("file", "File-based persistent storage"),
        DATABASE("database", "Database storage (future)");
        
        private final String code;
        private final String description;
        
        RepositoryType(String code, String description) {
            this.code = code;
            this.description = description;
        }
        
        public String getCode() { return code; }
        public String getDescription() { return description; }
    }
    
    private final Map<String, String> repositoryConfig = new HashMap<>();
    
    private RepositoryFactory() {
        // Default configuration
        repositoryConfig.put("file.base.path", 
            System.getProperty("user.home") + "/.spaceup/projects");
    }
    
    /**
     * Gets the singleton instance.
     */
    public static RepositoryFactory getInstance() {
        return INSTANCE;
    }
    
    /**
     * Creates a ProjectRepository of the specified type.
     * 
     * @param type repository type
     * @return ProjectRepository instance
     * @throws RepositoryException if creation fails
     */
    public ProjectRepository createProjectRepository(RepositoryType type) throws RepositoryException {
        switch (type) {
            case MEMORY:
                return new InMemoryProjectRepository();
            
            case FILE:
                return new FileProjectRepository(
                    repositoryConfig.get("file.base.path")
                );
            
            case DATABASE:
                throw new RepositoryException("Database repository not yet implemented");
            
            default:
                throw new RepositoryException("Unknown repository type: " + type);
        }
    }
    
    /**
     * Creates a ProjectRepository with default type (MEMORY).
     */
    public ProjectRepository createProjectRepository() throws RepositoryException {
        return createProjectRepository(RepositoryType.MEMORY);
    }
    
    /**
     * Creates a PointRepository of the specified type.
     * 
     * @param type repository type
     * @return PointRepository instance
     * @throws RepositoryException if creation fails
     */
    public PointRepository createPointRepository(RepositoryType type) throws RepositoryException {
        switch (type) {
            case MEMORY:
                return new InMemoryPointRepository();
            
            case FILE:
                // Could implement FilePointRepository
                throw new RepositoryException("File-based point repository not yet implemented");
            
            case DATABASE:
                throw new RepositoryException("Database repository not yet implemented");
            
            default:
                throw new RepositoryException("Unknown repository type: " + type);
        }
    }
    
    /**
     * Creates a PointRepository with default type (MEMORY).
     */
    public PointRepository createPointRepository() throws RepositoryException {
        return createPointRepository(RepositoryType.MEMORY);
    }
    
    /**
     * Sets configuration value.
     * 
     * @param key configuration key
     * @param value configuration value
     */
    public void setConfig(String key, String value) {
        if (key != null && value != null) {
            repositoryConfig.put(key, value);
        }
    }
    
    /**
     * Gets configuration value.
     * 
     * @param key configuration key
     * @return configuration value, or null if not found
     */
    public String getConfig(String key) {
        return repositoryConfig.get(key);
    }
    
    /**
     * Lists all supported repository types.
     */
    public RepositoryType[] getSupportedTypes() {
        return RepositoryType.values();
    }
}
