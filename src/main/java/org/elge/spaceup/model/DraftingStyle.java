package org.elge.spaceup.model;

/**
 * CAD Drafting Style presets controlling layer visibility, shading, symbols, and annotations.
 */
public enum DraftingStyle {
    STANDARD("Topographie Standard"),
    PLAN_MASSE("Plan de Masse (Architecture)"),
    VRD_RECOLEMENT("VRD & Récolement"),
    CADASTRE("Bornage & Cadastre");

    private final String displayName;

    DraftingStyle(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() { return displayName; }

    @Override
    public String toString() { return displayName; }
}
