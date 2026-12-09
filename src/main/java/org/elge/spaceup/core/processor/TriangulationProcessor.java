package org.elge.spaceup.core.processor;

import org.elge.spaceup.model.Point;
import org.elge.spaceup.model.Triangle;
import org.elge.spaceup.service.TriangulationService;

import java.util.List;

/**
 * Triangulation processor implementation.
 * Transforms a list of points into a Delaunay triangulation (with XY deduplication).
 * 
 * @author Expert Architecture
 */
public class TriangulationProcessor implements DataProcessor<List<Point>, List<Triangle>> {
    
    private final TriangulationService triangulationService = new TriangulationService();
    
    @Override
    public List<Triangle> process(List<Point> points) throws ProcessingException {
        try {
            if (points == null || points.isEmpty()) {
                throw new ProcessingException("Points list cannot be null or empty");
            }
            return triangulationService.triangulate(points);
        } catch (ProcessingException e) {
            throw e;
        } catch (Exception e) {
            throw new ProcessingException("Triangulation failed: " + e.getMessage(), e);
        }
    }
    
    @Override
    public String getProcessorName() {
        return "Delaunay Triangulation";
    }
}
