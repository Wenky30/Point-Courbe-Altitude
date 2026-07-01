package org.elge.spaceup.core.repository;

import org.elge.spaceup.model.Project;
import java.util.List;
import java.util.Optional;

/**
 * Repository interface for Project persistence.
 * Manages project storage, retrieval, and lifecycle.
 * 
 * Supports operations for:
 * - Creating new projects
 * - Loading existing projects
 * - Updating projects
 * - Deleting projects
 * - Listing all projects
 * 
 * @author Expert Architecture
 */
public interface ProjectRepository {
    
    /**
     * Saves a project (create or update).
     * 
     * @param project project to save
     * @return the saved project
     * @throws RepositoryException if save fails
     */
    Project save(Project project) throws RepositoryException;
    
    /**
     * Retrieves a project by ID.
     * 
     * @param projectId project ID
     * @return Optional containing project if found
     * @throws RepositoryException if retrieval fails
     */
    Optional<Project> findById(String projectId) throws RepositoryException;
    
    /**
     * Retrieves a project by name.
     * 
     * @param projectName project name
     * @return Optional containing project if found
     * @throws RepositoryException if retrieval fails
     */
    Optional<Project> findByName(String projectName) throws RepositoryException;
    
    /**
     * Retrieves all projects.
     * 
     * @return list of all projects
     * @throws RepositoryException if retrieval fails
     */
    List<Project> findAll() throws RepositoryException;
    
    /**
     * Deletes a project by ID.
     * 
     * @param projectId project ID
     * @return true if deleted, false if not found
     * @throws RepositoryException if deletion fails
     */
    boolean delete(String projectId) throws RepositoryException;
    
    /**
     * Checks if a project exists.
     * 
     * @param projectId project ID
     * @return true if project exists
     * @throws RepositoryException if check fails
     */
    boolean exists(String projectId) throws RepositoryException;
    
    /**
     * Gets the total count of projects.
     * 
     * @return project count
     * @throws RepositoryException if count fails
     */
    int count() throws RepositoryException;
    
    /**
     * Clears all projects.
     * Warning: This is destructive.
     * 
     * @throws RepositoryException if clear fails
     */
    void clear() throws RepositoryException;
    
    /**
     * Checks if repository is available and functional.
     * 
     * @return true if repository is accessible
     */
    boolean isAvailable();
    
    /**
     * Gets repository metadata/location.
     * For debugging and logging.
     * 
     * @return description of repository location
     */
    String getRepositoryInfo();
}
