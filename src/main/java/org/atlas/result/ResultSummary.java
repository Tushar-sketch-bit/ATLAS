package org.atlas.result;

import java.io.Serializable;
import java.util.List;

/**
 * Combined scoring snapshot used by /results and /actions.
 */
public class ResultSummary implements Serializable {

    private final List<AreaScoreView> scores;
    private final List<ActionCardView> actions;
    private final String selectedBranchLabel;
    private final String priorityArea;
    private final boolean needsDiscussion;

    public ResultSummary(List<AreaScoreView> scores,
                         List<ActionCardView> actions,
                         String selectedBranchLabel,
                         String priorityArea,
                         boolean needsDiscussion) {
        this.scores = scores;
        this.actions = actions;
        this.selectedBranchLabel = selectedBranchLabel;
        this.priorityArea = priorityArea;
        this.needsDiscussion = needsDiscussion;
    }

    public List<AreaScoreView> getScores() {
        return scores;
    }

    public List<ActionCardView> getActions() {
        return actions;
    }

    public String getSelectedBranchLabel() {
        return selectedBranchLabel;
    }

    public String getPriorityArea() {
        return priorityArea;
    }

    public boolean isNeedsDiscussion() {
        return needsDiscussion;
    }
}
