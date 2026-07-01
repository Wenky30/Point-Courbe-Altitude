package org.elge.spaceup.core.repository;

import org.elge.spaceup.model.Project;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory implementation of ProjectRepository.
 * Stores projects in a HashMap for fast access.
 * Data is lost when application terminates.
 * 
 * Suitable for:
 * - Session storage (current work)
 * - Testing
 * - Caching
 * 
 * @author Expert Architecture
 */
public class InMemoryProjectRepository implements ProjectRepository {
    
    private final Map<String, Project> projectsMap = new HashMap<>();
    
    @Override
    public Project save(Project project) throws RepositoryException {
        if (project == null || project.getId() == null) {
            throw new RepositoryException("Project and ID cannot be null");
        }
        projectsMap.put(project.getId(), project);
        return project;
    }
    
    @Override
    public Optional<Project> findById(String projectId) throws RepositoryException {
        if (projectId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(projectsMap.get(projectId));
    }
    
    @Override
    public Optional<Project> findByName(String projectName) throws RepositoryException {
        if (projectName == null) {
            return Optional.empty();
        }
        return projectsMap.values().stream()
            .filter(p -> projectName.equals(p.getName()))
            .findFirst();
    }
    
    @Override
    public List<Project> findAll() throws RepositoryException {
        return new ArrayList<>(projectsMap.values());
    }
    
    @Override
    public boolean delete(String projectId) throws RepositoryException {
        if (projectId == null) {
            return false;
        }
        return projectsMap.remove(projectId) != null;
    }
    
    @Override
    public boolean exists(String projectId) throws RepositoryException {
        if (projectId == null) {
            return false;
        }
        return projectsMap.containsKey(projectId);
    }
    
    @Override
    public int count() throws RepositoryException {
        return projectsMap.size();
    }
    
    @Override
    public void clear() throws RepositoryException {
        projectsMap.clear();
    }
    
    @Override
    public boolean isAvailable() {
        return true; // Always available (in-memory)
    }
    
    @Override
    public String getRepositoryInfo() {
        return "InMemoryProjectRepository (session storage, " + projectsMap.size() + " projects)";
    }
}
