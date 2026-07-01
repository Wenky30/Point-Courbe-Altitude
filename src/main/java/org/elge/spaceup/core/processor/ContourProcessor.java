package org.elge.spaceup.core.processor;

import org.elge.spaceup.model.ContourSegment;
import org.elge.spaceup.model.Triangle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Contour processor implementation.
 * Transforms triangles into contour segments.
 * 
 * @author Expert Architecture
 */
public class ContourProcessor implements DataProcessor<List<Triangle>, List<ContourSegment>> {
    
    private double equidistance;
    
    public ContourProcessor() {
        this.equidistance = 0.25;
    }
    
    public ContourProcessor(double equidistance) {
        this.equidistance = equidistance;
    }
    
    @Override
    public List<ContourSegment> process(List<Triangle> triangles) throws ProcessingException {
        try {
            if (triangles == null || triangles.isEmpty()) {
                throw new ProcessingException("Triangles list cannot be null or empty");
            }
            
            // Déléguer à ContourService existant pour la logique
            org.elge.spaceup.service.ContourService contourService = 
                new org.elge.spaceup.service.ContourService();
            
            // ContourService.generateContours(List<Triangle>, Map<String, List<Point>>, double)
            Map<String, List<org.elge.spaceup.model.Point>> manualLinks = new HashMap<>();
            return contourService.generateContours(triangles, manualLinks, equidistance);
            
        } catch (ProcessingException e) {
            throw e;
        } catch (Exception e) {
            throw new ProcessingException("Contour generation failed: " + e.getMessage(), e);
        }
    }
    
    @Override
    public String getProcessorName() {
        return "Contour Generation";
    }
    
    public void setEquidistance(double equidistance) {
        this.equidistance = equidistance;
    }
    
    public double getEquidistance() {
        return equidistance;
    }
}
