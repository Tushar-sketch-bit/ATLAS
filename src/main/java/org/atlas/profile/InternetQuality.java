package org.atlas.profile;

public enum InternetQuality {
    WEAK("Weak", "Unreliable, slow, or mobile-only connection"),
    GOOD("Good", "Stable connection for most daily work");

    private final String label;
    private final String description;

    InternetQuality(String label, String description) {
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
