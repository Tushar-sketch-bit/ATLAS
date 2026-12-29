package org.atlas.result;

import java.io.Serializable;

/**
 * View model for one prioritized action card on /actions.
 */
public class ActionCardView implements Serializable {

    private final String area;
    private final String areaLabel;
    private final String title;
    private final ActionPriority priority;
    private final String effort;
    private final ActionStatus status;
    private final int score;
    private final boolean strength;
    private final boolean priorityBranch;
    private final String whatYouToldUs;
    private final String whatYouMayNotKnow;
    private final String whatFitsSurroundings;
    private final String howWeCanHelp;

    public ActionCardView(String area,
                          String areaLabel,
                          String title,
                          ActionPriority priority,
                          String effort,
                          ActionStatus status,
                          int score,
                          boolean strength,
                          boolean priorityBranch,
                          String whatYouToldUs,
                          String whatYouMayNotKnow,
                          String whatFitsSurroundings,
                          String howWeCanHelp) {
        this.area = area;
        this.areaLabel = areaLabel;
        this.title = title;
        this.priority = priority;
        this.effort = effort;
        this.status = status;
        this.score = score;
        this.strength = strength;
        this.priorityBranch = priorityBranch;
        this.whatYouToldUs = whatYouToldUs;
        this.whatYouMayNotKnow = whatYouMayNotKnow;
        this.whatFitsSurroundings = whatFitsSurroundings;
        this.howWeCanHelp = howWeCanHelp;
    }

    public String getArea() {
        return area;
    }

    public String getAreaLabel() {
        return areaLabel;
    }

    public String getTitle() {
        return title;
    }

    public ActionPriority getPriority() {
        return priority;
    }

    public String getEffort() {
        return effort;
    }

    public ActionStatus getStatus() {
        return status;
    }

    public int getScore() {
        return score;
    }

    public boolean isStrength() {
        return strength;
    }

    public boolean isPriorityBranch() {
        return priorityBranch;
    }

    public String getWhatYouToldUs() {
        return whatYouToldUs;
    }

    public String getWhatYouMayNotKnow() {
        return whatYouMayNotKnow;
    }

    public String getWhatFitsSurroundings() {
        return whatFitsSurroundings;
    }

    public String getHowWeCanHelp() {
        return howWeCanHelp;
    }
}
