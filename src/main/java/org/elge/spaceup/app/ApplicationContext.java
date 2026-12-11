package org.elge.spaceup.app;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Simple Dependency Injection Container.
 * Manages singleton and prototype instances of application services.
 * 
 * Uses the Registry pattern to store and retrieve service instances.
 * 
 * @author Expert Architecture
 */
public class ApplicationContext {
    
    private static final ApplicationContext INSTANCE = new ApplicationContext();
    
    private final Map<Class<?>, Supplier<?>> bindings = new HashMap<>();
    private final Map<Class<?>, Object> singletons = new HashMap<>();
    private final Map<Class<?>, Boolean> isSingleton = new HashMap<>();
    
    private ApplicationContext() {
        initializeDefaults();
    }
    
    /**
     * Gets the singleton instance of ApplicationContext.
     */
    public static ApplicationContext getInstance() {
        return INSTANCE;
    }
    
    /**
     * Registers a service with a supplier and singleton behavior.
     * Singleton services are created once and reused.
     * 
     * @param type Service interface/class
     * @param supplier Factory function to create instances
     * @param <T> Service type
     */
    public <T> void registerSingleton(Class<T> type, Supplier<T> supplier) {
        if (type == null || supplier == null) {
            throw new IllegalArgumentException("Type and supplier cannot be null");
        }
        bindings.put(type, supplier);
        isSingleton.put(type, true);
        singletons.remove(type); // Invalidate cache
    }
    
    /**
     * Registers a service with a supplier and prototype behavior.
     * Prototype services are created fresh each time.
     * 
     * @param type Service interface/class
     * @param supplier Factory function to create instances
     * @param <T> Service type
     */
    public <T> void registerPrototype(Class<T> type, Supplier<T> supplier) {
        if (type == null || supplier == null) {
            throw new IllegalArgumentException("Type and supplier cannot be null");
        }
        bindings.put(type, supplier);
        isSingleton.put(type, false);
        singletons.remove(type); // Invalidate cache
    }
    
    /**
     * Gets an instance of the registered service.
     * For singletons, returns cached instance.
     * For prototypes, creates a new instance.
     * 
     * @param type Service interface/class
     * @param <T> Service type
     * @return Service instance
     * @throws IllegalArgumentException if service is not registered
     */
    @SuppressWarnings("unchecked")
    public <T> T get(Class<T> type) {
        Supplier<?> supplier = bindings.get(type);
        if (supplier == null) {
            throw new IllegalArgumentException("Service not registered: " + type.getName());
        }
        
        Boolean singleton = isSingleton.get(type);
        if (singleton == null || !singleton) {
            // Prototype: create new instance
            return (T) supplier.get();
        }
        
        // Singleton: return cached or create and cache
        Object instance = singletons.get(type);
        if (instance == null) {
            instance = supplier.get();
            singletons.put(type, instance);
        }
        return (T) instance;
    }
    
    /**
     * Checks if a service is registered.
     */
    public boolean isRegistered(Class<?> type) {
        return bindings.containsKey(type);
    }
    
    /**
     * Clears all registrations and singletons.
     * Useful for testing.
     */
    public void clear() {
        bindings.clear();
        singletons.clear();
        isSingleton.clear();
    }
    
    /**
     * Initializes default service registrations.
     */
    private void initializeDefaults() {
        // Core readers
        registerSingleton(
            org.elge.spaceup.core.reader.DataReader.class,
            () -> new org.elge.spaceup.core.reader.CsvDataReader()
        );
        
        // Core processors
        registerSingleton(
            org.elge.spaceup.core.processor.TriangulationProcessor.class,
            org.elge.spaceup.core.processor.TriangulationProcessor::new
        );
        
        registerSingleton(
            org.elge.spaceup.core.processor.ContourProcessor.class,
            () -> new org.elge.spaceup.core.processor.ContourProcessor()
        );
        
        // Core exporters
        registerSingleton(
            org.elge.spaceup.core.export.ExporterFactory.class,
            org.elge.spaceup.core.export.ExporterFactory::getInstance
        );
        
        // Legacy services (for backward compatibility)
        registerSingleton(
            org.elge.spaceup.service.CsvReaderService.class,
            org.elge.spaceup.service.CsvReaderService::new
        );
        
        registerSingleton(
            org.elge.spaceup.service.TriangulationService.class,
            org.elge.spaceup.service.TriangulationService::new
        );
        
        registerSingleton(
            org.elge.spaceup.service.ContourService.class,
            org.elge.spaceup.service.ContourService::new
        );
        
        registerSingleton(
            org.elge.spaceup.service.ExportService.class,
            org.elge.spaceup.service.ExportService::new
        );
        
        registerSingleton(
            org.elge.spaceup.service.PdfExportService.class,
            org.elge.spaceup.service.PdfExportService::new
        );

        registerSingleton(
            org.elge.spaceup.service.UpdateService.class,
            org.elge.spaceup.service.UpdateService::new
        );

        registerSingleton(
            org.elge.spaceup.service.TerrainAnalysisService.class,
            org.elge.spaceup.service.TerrainAnalysisService::new
        );

        registerSingleton(
            org.elge.spaceup.service.ProfileService.class,
            org.elge.spaceup.service.ProfileService::new
        );

        registerSingleton(
            org.elge.spaceup.service.SurfaceModelingService.class,
            () -> new org.elge.spaceup.service.SurfaceModelingService(
                get(org.elge.spaceup.service.TriangulationService.class),
                get(org.elge.spaceup.service.ContourService.class)
            )
        );

        registerSingleton(
            org.elge.spaceup.service.TerrainQaService.class,
            org.elge.spaceup.service.TerrainQaService::new
        );

        registerSingleton(
            org.elge.spaceup.service.GisExportService.class,
            org.elge.spaceup.service.GisExportService::new
        );

        registerSingleton(
            org.elge.spaceup.service.LandXmlDxfImportService.class,
            org.elge.spaceup.service.LandXmlDxfImportService::new
        );
    }
}
