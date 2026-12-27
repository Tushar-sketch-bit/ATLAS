package org.atlas.result;

public enum ActionStatus {
    NOT_STARTED("Not started"),
    IN_PROGRESS("In progress"),
    COMPLETED("Completed");

    private final String label;

    ActionStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
