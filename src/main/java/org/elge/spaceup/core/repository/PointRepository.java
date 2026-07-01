package org.elge.spaceup.core.repository;

import org.elge.spaceup.model.Point;
import java.util.List;
import java.util.Optional;

/**
 * Repository interface for Point persistence.
 * Abstracts data access layer from business logic.
 * 
 * Implementations can persist to memory, file, database, etc.
 * 
 * @author Expert Architecture
 */
public interface PointRepository {
    
    /**
     * Adds a point to the repository.
     * 
     * @param point point to add
     * @return the added point
     */
    Point add(Point point);
    
    /**
     * Adds multiple points to the repository.
     * 
     * @param points points to add
     * @return the added points
     */
    List<Point> addAll(List<Point> points);
    
    /**
     * Retrieves a point by ID.
     * 
     * @param id point ID
     * @return Optional containing point if found
     */
    Optional<Point> findById(String id);
    
    /**
     * Retrieves all points.
     * 
     * @return all points in repository
     */
    List<Point> findAll();
    
    /**
     * Updates an existing point.
     * 
     * @param point point to update
     * @return true if updated, false if not found
     */
    boolean update(Point point);
    
    /**
     * Removes a point by ID.
     * 
     * @param id point ID
     * @return true if removed, false if not found
     */
    boolean delete(String id);
    
    /**
     * Gets the total number of points.
     * 
     * @return point count
     */
    int count();
    
    /**
     * Clears all points from the repository.
     */
    void clear();
    
    /**
     * Checks if repository exists and is accessible.
     * 
     * @return true if repository is functional
     */
    boolean isAvailable();
}
