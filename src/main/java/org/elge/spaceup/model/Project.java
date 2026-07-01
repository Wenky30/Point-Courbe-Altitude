package org.elge.spaceup.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Project Aggregate Root.
 * Manages cohesive state of a topographic project:
 * points, triangles, contours, and metadata.
 * 
 * Guarantees data consistency and integrity.
 * 
 * @author Expert Architecture
 */
public class Project {
    
    private final String id;
    private String name;
    private String description;
    
    private List<Point> points;
    private List<Triangle> triangles;
    private List<ContourSegment> contours;
    private List<InterpolationRecord> interpolations;
    
    private ProjectMetadata metadata;
    private ProjectState state;
    
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    
    public Project(String name) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.description = "";
        
        this.points = new ArrayList<>();
        this.triangles = new ArrayList<>();
        this.contours = new ArrayList<>();
        this.interpolations = new ArrayList<>();
        
        this.metadata = new ProjectMetadata();
        this.state = ProjectState.EMPTY;
        
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }
    
    // Getters
    public String getId() { return id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public List<Point> getPoints() { return new ArrayList<>(points); }
    public List<Triangle> getTriangles() { return new ArrayList<>(triangles); }
    public List<ContourSegment> getContours() { return new ArrayList<>(contours); }
    public List<InterpolationRecord> getInterpolations() { return new ArrayList<>(interpolations); }
    public ProjectMetadata getMetadata() { return metadata; }
    public ProjectState getState() { return state; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    
    // Setters
    public void setName(String name) { 
        this.name = name; 
        this.updatedAt = LocalDateTime.now();
    }
    
    public void setDescription(String description) { 
        this.description = description; 
        this.updatedAt = LocalDateTime.now();
    }
    
    // Data management methods
    /**
     * Loads points into the project.
     * Clears existing points and resets downstream data.
     */
    public void loadPoints(List<Point> newPoints) {
        if (newPoints == null || newPoints.isEmpty()) {
            throw new IllegalArgumentException("Points cannot be null or empty");
        }
        this.points = new ArrayList<>(newPoints);
        this.triangles.clear();
        this.contours.clear();
        this.interpolations.clear();
        this.state = ProjectState.POINTS_LOADED;
        this.updatedAt = LocalDateTime.now();
    }
    
    /**
     * Sets triangulation results.
     */
    public void setTriangles(List<Triangle> newTriangles) {
        if (newTriangles == null) {
            throw new IllegalArgumentException("Triangles cannot be null");
        }
        this.triangles = new ArrayList<>(newTriangles);
        this.contours.clear();
        this.interpolations.clear();
        this.state = ProjectState.TRIANGULATED;
        this.updatedAt = LocalDateTime.now();
    }
    
    /**
     * Sets contour results.
     */
    public void setContours(List<ContourSegment> newContours) {
        if (newContours == null) {
            throw new IllegalArgumentException("Contours cannot be null");
        }
        this.contours = new ArrayList<>(newContours);
        this.state = ProjectState.CONTOURED;
        this.updatedAt = LocalDateTime.now();
    }
    
    /**
     * Sets interpolation results.
     */
    public void setInterpolations(List<InterpolationRecord> newInterpolations) {
        if (newInterpolations == null) {
            throw new IllegalArgumentException("Interpolations cannot be null");
        }
        this.interpolations = new ArrayList<>(newInterpolations);
        this.updatedAt = LocalDateTime.now();
    }
    
    /**
     * Checks if project is ready for export.
     */
    public boolean isReadyForExport() {
        return state == ProjectState.CONTOURED || state == ProjectState.TRIANGULATED;
    }
    
    @Override
    public String toString() {
        return String.format("Project{id='%s', name='%s', state=%s, points=%d, triangles=%d, contours=%d}",
                id, name, state, points.size(), triangles.size(), contours.size());
    }
}
