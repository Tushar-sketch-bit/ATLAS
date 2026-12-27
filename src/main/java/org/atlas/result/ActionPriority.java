package org.atlas.result;

public enum ActionPriority {
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low");

    private final String label;

    ActionPriority(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
