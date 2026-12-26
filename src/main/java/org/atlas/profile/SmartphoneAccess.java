package org.atlas.profile;

public enum SmartphoneAccess {
    FEW("Few", "Only some staff have smartphones, or devices are shared"),
    MOST("Most", "Most staff can use a smartphone for work");

    private final String label;
    private final String description;

    SmartphoneAccess(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }
}
