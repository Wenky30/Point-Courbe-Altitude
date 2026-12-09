package org.elge.spaceup.model;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonAutoDetect(
    fieldVisibility = JsonAutoDetect.Visibility.ANY,
    getterVisibility = JsonAutoDetect.Visibility.NONE,
    setterVisibility = JsonAutoDetect.Visibility.NONE,
    isGetterVisibility = JsonAutoDetect.Visibility.NONE
)
public class Project {
    
    private String id;
    private String name;
    private String description;
    
    private List<Point> points;
    private List<Triangle> triangles;
    private List<ContourSegment> contours;
    private List<InterpolationRecord> interpolations;
    private Map<String, String> linkColorHexMap;
    private Set<String> closedLoops;
    
    private ProjectMetadata metadata;
    private ProjectState state;
    
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Project() {
        this("Nouveau Projet");
    }
    
    public Project(String name) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.description = "";
        
        this.points = new ArrayList<>();
        this.triangles = new ArrayList<>();
        this.contours = new ArrayList<>();
        this.interpolations = new ArrayList<>();
        this.linkColorHexMap = new HashMap<>();
        this.closedLoops = new HashSet<>();
        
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
    public Map<String, String> getLinkColorHexMap() { return linkColorHexMap != null ? new HashMap<>(linkColorHexMap) : new HashMap<>(); }
    public Set<String> getClosedLoops() { return closedLoops != null ? new HashSet<>(closedLoops) : new HashSet<>(); }
    public ProjectMetadata getMetadata() { return metadata; }
    public ProjectState getState() { return state; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    
    // Setters
    public void setId(String id) { this.id = id; }

    public void setName(String name) { 
        this.name = name; 
        this.updatedAt = LocalDateTime.now();
    }
    
    public void setDescription(String description) { 
        this.description = description; 
        this.updatedAt = LocalDateTime.now();
    }

    public void setPoints(List<Point> points) {
        this.points = points != null ? new ArrayList<>(points) : new ArrayList<>();
    }

    public void setMetadata(ProjectMetadata metadata) {
        this.metadata = metadata != null ? metadata : new ProjectMetadata();
    }

    public void setState(ProjectState state) {
        this.state = state != null ? state : ProjectState.EMPTY;
    }

    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public void setLinkColorHexMap(Map<String, String> linkColorHexMap) {
        this.linkColorHexMap = linkColorHexMap != null ? new HashMap<>(linkColorHexMap) : new HashMap<>();
    }

    public void setClosedLoops(Set<String> closedLoops) {
        this.closedLoops = closedLoops != null ? new HashSet<>(closedLoops) : new HashSet<>();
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
    @JsonIgnore
    public boolean isReadyForExport() {
        return state == ProjectState.CONTOURED || state == ProjectState.TRIANGULATED;
    }
    
    @Override
    public String toString() {
        return String.format("Project{id='%s', name='%s', state=%s, points=%d, triangles=%d, contours=%d}",
                id, name, state, points.size(), triangles.size(), contours.size());
    }
}
