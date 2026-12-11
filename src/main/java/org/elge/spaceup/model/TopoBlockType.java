package org.elge.spaceup.model;

import java.util.Locale;

/**
 * Standard CAD/Surveying block symbols automatically resolved from point codes/descriptions.
 */
public enum TopoBlockType {
    NONE("BLK_POINT", "#e74c3c", "Point simple"),
    BORNE("BLK_BORNE", "#dc2626", "Borne cadastrale"),
    REGARD("BLK_REGARD", "#2563eb", "Regard / Tampon"),
    POTEAU("BLK_POTEAU", "#7c3aed", "Poteau / Candélabre"),
    ARBRE("BLK_ARBRE", "#16a34a", "Arbre / Végétation"),
    REPERE("BLK_REPERE", "#ea580c", "Repère NGF / Station");

    private final String dxfBlockName;
    private final String defaultHexColor;
    private final String label;

    TopoBlockType(String dxfBlockName, String defaultHexColor, String label) {
        this.dxfBlockName = dxfBlockName;
        this.defaultHexColor = defaultHexColor;
        this.label = label;
    }

    public String getDxfBlockName() { return dxfBlockName; }
    public String getDefaultHexColor() { return defaultHexColor; }
    public String getLabel() { return label; }

    public static TopoBlockType fromDescription(String description) {
        if (description == null || description.isBlank()) {
            return NONE;
        }
        String u = description.trim().toUpperCase(Locale.ROOT);
        if (u.contains("BORNE") || u.equals("B") || u.startsWith("BORN")) return BORNE;
        if (u.contains("REGARD") || u.contains("TAMPON") || u.startsWith("REG") || u.equals("TP")) return REGARD;
        if (u.contains("POTEAU") || u.contains("LAMP") || u.contains("CAND") || u.startsWith("POT")) return POTEAU;
        if (u.contains("ARBRE") || u.contains("ARB") || u.contains("HAIE")) return ARBRE;
        if (u.contains("REPERE") || u.contains("NGF") || u.contains("STATION") || u.equals("ST")) return REPERE;
        return NONE;
    }
}
