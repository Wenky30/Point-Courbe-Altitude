package org.elge.spaceup.model;

/**
 * Project lifecycle states.
 * 
 * @author Expert Architecture
 */
public enum ProjectState {
    EMPTY("Project créé, vide"),
    POINTS_LOADED("Points chargés"),
    TRIANGULATED("Triangulation effectuée"),
    CONTOURED("Courbes de niveau générées"),
    EXPORTED("Données exportées");
    
    private final String description;
    
    ProjectState(String description) {
        this.description = description;
    }
    
    public String getDescription() {
        return description;
    }
}
