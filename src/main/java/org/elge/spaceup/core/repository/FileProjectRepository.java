package org.elge.spaceup.core.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.elge.spaceup.model.Project;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * File-based implementation of ProjectRepository.
 * Persists projects as JSON files on disk.
 * Each project is stored in a separate JSON file.
 * 
 * Directory structure:
 * projects/
 * ├── project_1.json
 * ├── project_2.json
 * └── .metadata
 * 
 * Suitable for:
 * - Persistent storage
 * - Project history
 * - Backup/restore
 * - Local file system storage
 * 
 * @author Expert Architecture
 */
public class FileProjectRepository implements ProjectRepository {
    
    private final Path projectsDirectory;
    private final ObjectMapper objectMapper;
    private static final String PROJECT_EXTENSION = ".json";
    
    /**
     * Creates a new FileProjectRepository.
     * 
     * @param repositoryPath root directory for projects
     * @throws RepositoryException if directory cannot be created
     */
    public FileProjectRepository(String repositoryPath) throws RepositoryException {
        this.projectsDirectory = Paths.get(repositoryPath);
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
        this.objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.objectMapper.enable(SerializationFeature.INDENT_OUTPUT);
        
        // Ensure directory exists
        try {
            Files.createDirectories(projectsDirectory);
        } catch (Exception e) {
            throw new RepositoryException("Cannot create repository directory: " + repositoryPath, e);
        }
    }
    
    /**
     * Default: uses 'projects' directory in user home.
     */
    public FileProjectRepository() throws RepositoryException {
        this(Paths.get(System.getProperty("user.home"), ".spaceup", "projects").toString());
    }
    
    @Override
    public Project save(Project project) throws RepositoryException {
        if (project == null || project.getId() == null) {
            throw new RepositoryException("Project and ID cannot be null");
        }
        
        try {
            Path filePath = getProjectFilePath(project.getId());
            objectMapper.writeValue(filePath.toFile(), project);
            return project;
        } catch (Exception e) {
            throw new RepositoryException("Failed to save project: " + project.getId(), e);
        }
    }
    
    @Override
    public Optional<Project> findById(String projectId) throws RepositoryException {
        if (projectId == null) {
            return Optional.empty();
        }
        
        try {
            Path filePath = getProjectFilePath(projectId);
            if (!Files.exists(filePath)) {
                return Optional.empty();
            }
            
            Project project = objectMapper.readValue(filePath.toFile(), Project.class);
            return Optional.of(project);
        } catch (Exception e) {
            throw new RepositoryException("Failed to load project: " + projectId, e);
        }
    }
    
    @Override
    public Optional<Project> findByName(String projectName) throws RepositoryException {
        if (projectName == null) {
            return Optional.empty();
        }
        
        return findAll().stream()
            .filter(p -> projectName.equals(p.getName()))
            .findFirst();
    }
    
    @Override
    public List<Project> findAll() throws RepositoryException {
        List<Project> projects = new ArrayList<>();
        
        try {
            File[] files = projectsDirectory.toFile()
                .listFiles((dir, name) -> name.endsWith(PROJECT_EXTENSION));
            
            if (files != null) {
                for (File file : files) {
                    try {
                        Project project = objectMapper.readValue(file, Project.class);
                        projects.add(project);
                    } catch (Exception e) {
                        // Log and continue with other projects
                        System.err.println("Failed to load project from " + file.getName() + ": " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            throw new RepositoryException("Failed to list projects", e);
        }
        
        return projects;
    }
    
    @Override
    public boolean delete(String projectId) throws RepositoryException {
        if (projectId == null) {
            return false;
        }
        
        try {
            Path filePath = getProjectFilePath(projectId);
            return Files.deleteIfExists(filePath);
        } catch (Exception e) {
            throw new RepositoryException("Failed to delete project: " + projectId, e);
        }
    }
    
    @Override
    public boolean exists(String projectId) throws RepositoryException {
        if (projectId == null) {
            return false;
        }
        
        try {
            Path filePath = getProjectFilePath(projectId);
            return Files.exists(filePath);
        } catch (Exception e) {
            throw new RepositoryException("Failed to check project existence: " + projectId, e);
        }
    }
    
    @Override
    public int count() throws RepositoryException {
        try {
            File[] files = projectsDirectory.toFile()
                .listFiles((dir, name) -> name.endsWith(PROJECT_EXTENSION));
            return files != null ? files.length : 0;
        } catch (Exception e) {
            throw new RepositoryException("Failed to count projects", e);
        }
    }
    
    @Override
    public void clear() throws RepositoryException {
        try {
            File[] files = projectsDirectory.toFile()
                .listFiles((dir, name) -> name.endsWith(PROJECT_EXTENSION));
            
            if (files != null) {
                for (File file : files) {
                    Files.deleteIfExists(file.toPath());
                }
            }
        } catch (Exception e) {
            throw new RepositoryException("Failed to clear repository", e);
        }
    }
    
    @Override
    public boolean isAvailable() {
        return Files.isDirectory(projectsDirectory) && Files.isWritable(projectsDirectory);
    }
    
    @Override
    public String getRepositoryInfo() {
        try {
            return String.format("FileProjectRepository at %s (%d projects)", 
                projectsDirectory.toAbsolutePath(), 
                count());
        } catch (RepositoryException e) {
            return "FileProjectRepository at " + projectsDirectory.toAbsolutePath() + " (unavailable)";
        }
    }
    
    /**
     * Gets the file path for a project ID.
     */
    private Path getProjectFilePath(String projectId) {
        return projectsDirectory.resolve(projectId + PROJECT_EXTENSION);
    }
}
