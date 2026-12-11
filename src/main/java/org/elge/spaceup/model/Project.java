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
    private Set<String> breaklineDescriptions;
    private List<List<Point>> customBreaklines;
    private List<AlignmentAxis> axes;
    private List<Parcel> parcels;
    private List<Point> outerBoundary;
    private List<List<Point>> holePolygons;
    private Set<String> deletedTriangleKeys;
    private Set<String> swappedEdgeKeys;
    private List<DimensionAnnotation> dimensions;
    private List<LayoutSheetConfig> layouts;
    private String comparisonSurfaceName;
    private List<Triangle> comparisonTriangles;
    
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
        this.breaklineDescriptions = new HashSet<>();
        this.customBreaklines = new ArrayList<>();
        this.axes = new ArrayList<>();
        this.parcels = new ArrayList<>();
        this.outerBoundary = new ArrayList<>();
        this.holePolygons = new ArrayList<>();
        this.deletedTriangleKeys = new HashSet<>();
        this.swappedEdgeKeys = new HashSet<>();
        this.dimensions = new ArrayList<>();
        this.layouts = new ArrayList<>();
        this.comparisonSurfaceName = null;
        this.comparisonTriangles = new ArrayList<>();
        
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
    public Set<String> getBreaklineDescriptions() { return breaklineDescriptions != null ? new HashSet<>(breaklineDescriptions) : new HashSet<>(); }
    public List<List<Point>> getCustomBreaklines() {
        if (customBreaklines == null) return new ArrayList<>();
        List<List<Point>> copy = new ArrayList<>(customBreaklines.size());
        for (List<Point> line : customBreaklines) {
            copy.add(line != null ? new ArrayList<>(line) : new ArrayList<>());
        }
        return copy;
    }
    public List<AlignmentAxis> getAxes() { return axes != null ? new ArrayList<>(axes) : new ArrayList<>(); }
    public List<Parcel> getParcels() { return parcels != null ? new ArrayList<>(parcels) : new ArrayList<>(); }
    public List<Point> getOuterBoundary() { return outerBoundary != null ? new ArrayList<>(outerBoundary) : new ArrayList<>(); }
    public List<List<Point>> getHolePolygons() {
        if (holePolygons == null) return new ArrayList<>();
        List<List<Point>> copy = new ArrayList<>(holePolygons.size());
        for (List<Point> hole : holePolygons) {
            copy.add(hole != null ? new ArrayList<>(hole) : new ArrayList<>());
        }
        return copy;
    }
    public Set<String> getDeletedTriangleKeys() { return deletedTriangleKeys != null ? new HashSet<>(deletedTriangleKeys) : new HashSet<>(); }
    public Set<String> getSwappedEdgeKeys() { return swappedEdgeKeys != null ? new HashSet<>(swappedEdgeKeys) : new HashSet<>(); }
    public List<DimensionAnnotation> getDimensions() { return dimensions != null ? new ArrayList<>(dimensions) : new ArrayList<>(); }
    public List<LayoutSheetConfig> getLayouts() { return layouts != null ? new ArrayList<>(layouts) : new ArrayList<>(); }
    public String getComparisonSurfaceName() { return comparisonSurfaceName; }
    public List<Triangle> getComparisonTriangles() {
        return comparisonTriangles != null ? new ArrayList<>(comparisonTriangles) : new ArrayList<>();
    }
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

    public void setBreaklineDescriptions(Set<String> breaklineDescriptions) {
        this.breaklineDescriptions = breaklineDescriptions != null ? new HashSet<>(breaklineDescriptions) : new HashSet<>();
    }

    public void setCustomBreaklines(List<List<Point>> customBreaklines) {
        if (customBreaklines == null) {
            this.customBreaklines = new ArrayList<>();
            return;
        }
        List<List<Point>> copy = new ArrayList<>(customBreaklines.size());
        for (List<Point> line : customBreaklines) {
            if (line != null && !line.isEmpty()) {
                copy.add(new ArrayList<>(line));
            }
        }
        this.customBreaklines = copy;
    }

    public void setAxes(List<AlignmentAxis> axes) {
        this.axes = axes != null ? new ArrayList<>(axes) : new ArrayList<>();
    }

    public void setParcels(List<Parcel> parcels) {
        this.parcels = parcels != null ? new ArrayList<>(parcels) : new ArrayList<>();
    }

    public void setOuterBoundary(List<Point> outerBoundary) {
        this.outerBoundary = outerBoundary != null ? new ArrayList<>(outerBoundary) : new ArrayList<>();
    }

    public void setHolePolygons(List<List<Point>> holePolygons) {
        if (holePolygons == null) {
            this.holePolygons = new ArrayList<>();
            return;
        }
        List<List<Point>> copy = new ArrayList<>(holePolygons.size());
        for (List<Point> hole : holePolygons) {
            if (hole != null && !hole.isEmpty()) {
                copy.add(new ArrayList<>(hole));
            }
        }
        this.holePolygons = copy;
    }

    public void setDeletedTriangleKeys(Set<String> deletedTriangleKeys) {
        this.deletedTriangleKeys = deletedTriangleKeys != null ? new HashSet<>(deletedTriangleKeys) : new HashSet<>();
    }

    public void setSwappedEdgeKeys(Set<String> swappedEdgeKeys) {
        this.swappedEdgeKeys = swappedEdgeKeys != null ? new HashSet<>(swappedEdgeKeys) : new HashSet<>();
    }

    public void setDimensions(List<DimensionAnnotation> dimensions) {
        this.dimensions = dimensions != null ? new ArrayList<>(dimensions) : new ArrayList<>();
    }

    public void setLayouts(List<LayoutSheetConfig> layouts) {
        this.layouts = layouts != null ? new ArrayList<>(layouts) : new ArrayList<>();
    }

    public void setComparisonSurfaceName(String comparisonSurfaceName) {
        this.comparisonSurfaceName = comparisonSurfaceName;
    }

    public void setComparisonTriangles(List<Triangle> comparisonTriangles) {
        this.comparisonTriangles = comparisonTriangles != null ? new ArrayList<>(comparisonTriangles) : new ArrayList<>();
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
