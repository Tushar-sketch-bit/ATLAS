package org.atlas.result;

import java.io.Serializable;

/**
 * View model for one area row on /results.
 */
public class AreaScoreView implements Serializable {

    private final String area;
    private final String label;
    private final double average;
    private final int score;
    private final boolean strength;
    private final String statusLabel;
    private final boolean priorityBranch;
    private final String lowestStatement;
    private final int lowestRating;
    private final String lowestRatingLabel;

    public AreaScoreView(String area,
                         String label,
                         double average,
                         int score,
                         boolean strength,
                         boolean priorityBranch,
                         String lowestStatement,
                         int lowestRating,
                         String lowestRatingLabel) {
        this.area = area;
        this.label = label;
        this.average = average;
        this.score = score;
        this.strength = strength;
        this.statusLabel = strength ? "Strength" : "Area to improve";
        this.priorityBranch = priorityBranch;
        this.lowestStatement = lowestStatement;
        this.lowestRating = lowestRating;
        this.lowestRatingLabel = lowestRatingLabel;
    }

    public String getArea() {
        return area;
    }

    public String getLabel() {
        return label;
    }

    public double getAverage() {
        return average;
    }

    public int getScore() {
        return score;
    }

    public boolean isStrength() {
        return strength;
    }

    public String getStatusLabel() {
        return statusLabel;
    }

    public boolean isPriorityBranch() {
        return priorityBranch;
    }

    public String getLowestStatement() {
        return lowestStatement;
    }

    public int getLowestRating() {
        return lowestRating;
    }

    public String getLowestRatingLabel() {
        return lowestRatingLabel;
    }
}
