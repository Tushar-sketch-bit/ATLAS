package org.atlas.assessment;

import java.util.List;

/**
 * View model powering the pure-CSS visual questionnaire stepper.
 */
public class StepperModel {

    private final List<StepItem> items;
    private final int currentNumber;
    private final int totalSteps;
    private final int completedCount;
    private final String currentLabel;

    public StepperModel(List<StepItem> items, int currentNumber, int totalSteps, int completedCount, String currentLabel) {
        this.items = items;
        this.currentNumber = currentNumber;
        this.totalSteps = totalSteps;
        this.completedCount = completedCount;
        this.currentLabel = currentLabel;
    }

    public List<StepItem> getItems() {
        return items;
    }

    public int getCurrentNumber() {
        return currentNumber;
    }

    public int getTotalSteps() {
        return totalSteps;
    }

    public int getCompletedCount() {
        return completedCount;
    }

    public String getCurrentLabel() {
        return currentLabel;
    }

    public String getProgressClass() {
        int clamped = Math.max(0, Math.min(totalSteps, completedCount));
        return "progress-fill--" + clamped;
    }

    public static class StepItem {
        private final String key;
        private final int number;
        private final String label;
        private final String href;
        private final boolean active;
        private final boolean completed;

        public StepItem(String key, int number, String label, String href, boolean active, boolean completed) {
            this.key = key;
            this.number = number;
            this.label = label;
            this.href = href;
            this.active = active;
            this.completed = completed;
        }

        public String getKey() {
            return key;
        }

        public int getNumber() {
            return number;
        }

        public String getLabel() {
            return label;
        }

        public String getHref() {
            return href;
        }

        public boolean isActive() {
            return active;
        }

        public boolean isCompleted() {
            return completed;
        }
    }
}
