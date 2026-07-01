package org.elge.spaceup.app;

import org.elge.spaceup.core.export.DataExporter;
import org.elge.spaceup.core.export.ExporterFactory;
import org.elge.spaceup.core.processor.ContourProcessor;
import org.elge.spaceup.core.processor.DataProcessor;
import org.elge.spaceup.core.processor.ProcessingException;
import org.elge.spaceup.core.processor.TriangulationProcessor;
import org.elge.spaceup.core.reader.DataReader;
import org.elge.spaceup.core.export.ExportException;
import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Project;
import org.elge.spaceup.model.Triangle;

import org.elge.spaceup.core.repository.ProjectRepository;
import org.elge.spaceup.core.repository.RepositoryException;
import org.elge.spaceup.core.repository.RepositoryFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Project Manager - Central orchestrator for all project workflows.
 * 
 * Manages the complete lifecycle:
 * - Create and load projects
 * - Import/load data
 * - Process data (triangulation, contouring)
 * - Export results
 * - Persist projects to repository
 * 
 * All operations preserve data integrity and project state.
 * 
 * @author Expert Architecture
 */
public class ProjectManager {
    
    private final ApplicationContext context;
    private final DataReader dataReader;
    private final TriangulationProcessor triangulationProcessor;
    private final ContourProcessor contourProcessor;
    private final ExporterFactory exporterFactory;
    private final ProjectRepository projectRepository;
    
    private Project currentProject;
    
    /**
     * Creates a new ProjectManager with injected dependencies.
     * Uses in-memory repository by default (session storage).
     */
    public ProjectManager(ApplicationContext context) throws RepositoryException {
        this(context, RepositoryFactory.getInstance().createProjectRepository());
    }
    
    /**
     * Creates a new ProjectManager with explicit repository.
     * 
     * @param context DI container
     * @param projectRepository repository for project persistence
     */
    public ProjectManager(ApplicationContext context, ProjectRepository projectRepository) {
        this.context = context;
        this.projectRepository = projectRepository;
        this.dataReader = context.get(DataReader.class);
        this.triangulationProcessor = context.get(TriangulationProcessor.class);
        this.contourProcessor = context.get(ContourProcessor.class);
        this.exporterFactory = context.get(ExporterFactory.class);
    }
    
    /**
     * Creates a new project and saves it to repository.
     * 
     * @param projectName project name
     * @return created project
     * @throws RepositoryException if save fails
     */
    public Project createProject(String projectName) throws RepositoryException {
        this.currentProject = new Project(projectName);
        projectRepository.save(currentProject);
        return currentProject;
    }
    
    /**
     * Loads a project from repository by ID.
     * 
     * @param projectId project ID
     * @return loaded project
     * @throws RepositoryException if load fails
     * @throws IllegalArgumentException if project not found
     */
    public Project loadProject(String projectId) throws RepositoryException {
        Optional<Project> project = projectRepository.findById(projectId);
        if (project.isEmpty()) {
            throw new IllegalArgumentException("Project not found: " + projectId);
        }
        this.currentProject = project.get();
        return currentProject;
    }
    
    /**
     * Loads a project from repository by name.
     * 
     * @param projectName project name
     * @return loaded project
     * @throws RepositoryException if load fails
     * @throws IllegalArgumentException if project not found
     */
    public Project loadProjectByName(String projectName) throws RepositoryException {
        Optional<Project> project = projectRepository.findByName(projectName);
        if (project.isEmpty()) {
            throw new IllegalArgumentException("Project not found: " + projectName);
        }
        this.currentProject = project.get();
        return currentProject;
    }
    
    /**
     * Saves the current project to repository.
     * 
     * @throws RepositoryException if save fails
     * @throws IllegalStateException if no project is active
     */
    public void saveCurrentProject() throws RepositoryException {
        if (currentProject == null) {
            throw new IllegalStateException("No project is currently active.");
        }
        projectRepository.save(currentProject);
    }
    
    /**
     * Lists all projects in repository.
     * 
     * @return list of all projects
     * @throws RepositoryException if listing fails
     */
    public List<Project> listProjects() throws RepositoryException {
        return projectRepository.findAll();
    }
    
    /**
     * Deletes a project from repository.
     * 
     * @param projectId project ID
     * @throws RepositoryException if deletion fails
     */
    public void deleteProject(String projectId) throws RepositoryException {
        if (projectRepository.delete(projectId)) {
            if (currentProject != null && currentProject.getId().equals(projectId)) {
                currentProject = null;
            }
        }
    }
    
    /**
     * Gets repository info (for debugging).
     */
    public String getRepositoryInfo() {
        return projectRepository.getRepositoryInfo();
    }
    
    /**
     * Gets the current project.
     */
    public Project getCurrentProject() {
        return currentProject;
    }
    
    /**
     * Sets the current project.
     */
    public void setCurrentProject(Project project) {
        this.currentProject = project;
    }
    
    /**
     * Loads data from a source file into the current project.
     * 
     * @param filePath path to data file (CSV, etc.)
     * @return loaded points
     * @throws IOException if file reading fails
     * @throws IllegalStateException if no project is active
     */
    public List<Point> importData(String filePath) throws IOException {
        if (currentProject == null) {
            throw new IllegalStateException("No project is currently active. Create one first.");
        }
        
        List<Point> points = dataReader.read(filePath);
        currentProject.loadPoints(points);
        return points;
    }
    
    /**
     * Performs triangulation on the current project's points.
     * 
     * @return triangles generated
     * @throws ProcessingException if triangulation fails
     * @throws IllegalStateException if project is not ready
     */
    public List<Triangle> triangulate() throws ProcessingException {
        if (currentProject == null || currentProject.getPoints().isEmpty()) {
            throw new IllegalStateException("Project must have points loaded before triangulation.");
        }
        
        List<Triangle> triangles = triangulationProcessor.process(currentProject.getPoints());
        currentProject.setTriangles(triangles);
        return triangles;
    }
    
    /**
     * Generates contour segments from the triangulation.
     * 
     * @return contour segments generated
     * @throws ProcessingException if contour generation fails
     * @throws IllegalStateException if project is not ready
     */
    public List<ContourSegment> generateContours() throws ProcessingException {
        if (currentProject == null || currentProject.getTriangles().isEmpty()) {
            throw new IllegalStateException("Project must be triangulated before contouring.");
        }
        
        List<ContourSegment> contours = contourProcessor.process(currentProject.getTriangles());
        currentProject.setContours(contours);
        return contours;
    }
    
    /**
     * Sets the equidistance for contour generation.
     */
    public void setEquidistance(double equidistance) {
        contourProcessor.setEquidistance(equidistance);
    }
    
    /**
     * Exports the current project to the specified format.
     * 
     * @param format export format (e.g., "dxf", "pdf")
     * @param destination output file path
     * @throws ExportException if export fails
     * @throws IllegalArgumentException if format is not supported
     * @throws IllegalStateException if project is not ready for export
     */
    public void export(String format, Path destination) throws ExportException {
        if (currentProject == null || !currentProject.isReadyForExport()) {
            throw new IllegalStateException("Project must have contours before export.");
        }
        
        DataExporter exporter = exporterFactory.createExporter(format);
        exporter.export(currentProject, destination);
    }
    
    /**
     * Complete workflow: import -> triangulate -> contour -> export.
     * 
     * @param inputFile input data file
     * @param outputFile output file
     * @param format export format
     * @throws IOException if file I/O fails
     * @throws ProcessingException if data processing fails
     * @throws ExportException if export fails
     */
    public void processComplete(String inputFile, String outputFile, String format) 
            throws IOException, ProcessingException, ExportException {
        
        // Import
        importData(inputFile);
        
        // Triangulate
        triangulate();
        
        // Contour
        generateContours();
        
        // Export
        export(format, Path.of(outputFile));
    }
    
    /**
     * Gets supported export formats.
     */
    public java.util.Set<String> getSupportedExportFormats() {
        return exporterFactory.getSupportedFormats();
    }
    
    /**
     * Checks if an export format is supported.
     */
    public boolean isFormatSupported(String format) {
        return exporterFactory.isFormatSupported(format);
    }
}
