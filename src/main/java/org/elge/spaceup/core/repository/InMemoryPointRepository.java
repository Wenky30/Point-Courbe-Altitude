package org.elge.spaceup.core.repository;

import org.elge.spaceup.model.Point;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory implementation of PointRepository.
 * Stores points in a HashMap for fast access.
 * Data is lost when application terminates.
 * 
 * Suitable for:
 * - Session storage (current work)
 * - Testing
 * - Caching
 * 
 * @author Expert Architecture
 */
public class InMemoryPointRepository implements PointRepository {
    
    private final Map<String, Point> pointsMap = new HashMap<>();
    
    @Override
    public Point add(Point point) {
        if (point == null || point.getId() == null) {
            throw new IllegalArgumentException("Point and ID cannot be null");
        }
        pointsMap.put(point.getId(), point);
        return point;
    }
    
    @Override
    public List<Point> addAll(List<Point> points) {
        if (points == null) {
            throw new IllegalArgumentException("Points list cannot be null");
        }
        for (Point point : points) {
            add(point);
        }
        return new ArrayList<>(points);
    }
    
    @Override
    public Optional<Point> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(pointsMap.get(id));
    }
    
    @Override
    public List<Point> findAll() {
        return new ArrayList<>(pointsMap.values());
    }
    
    @Override
    public boolean update(Point point) {
        if (point == null || point.getId() == null) {
            throw new IllegalArgumentException("Point and ID cannot be null");
        }
        if (!pointsMap.containsKey(point.getId())) {
            return false;
        }
        pointsMap.put(point.getId(), point);
        return true;
    }
    
    @Override
    public boolean delete(String id) {
        if (id == null) {
            return false;
        }
        return pointsMap.remove(id) != null;
    }
    
    @Override
    public int count() {
        return pointsMap.size();
    }
    
    @Override
    public void clear() {
        pointsMap.clear();
    }
    
    @Override
    public boolean isAvailable() {
        return true; // Always available (in-memory)
    }
}
