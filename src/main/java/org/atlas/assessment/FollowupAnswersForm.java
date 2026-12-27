package org.atlas.assessment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Stage 2 of the branch follow-up screen (plus wrap-up prompts for needsDiscussion).
 */
public class FollowupAnswersForm {

    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String q1Followup;

    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String q2Followup;

    @NotBlank(message = "Please tell us what you tried before.")
    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String triedBefore;

    @NotBlank(message = "Please tell us what result you want in 3 months.")
    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String goal3Months;

    public String getQ1Followup() {
        return q1Followup;
    }

    public void setQ1Followup(String q1Followup) {
        this.q1Followup = q1Followup;
    }

    public String getQ2Followup() {
        return q2Followup;
    }

    public void setQ2Followup(String q2Followup) {
        this.q2Followup = q2Followup;
    }

    public String getTriedBefore() {
        return triedBefore;
    }

    public void setTriedBefore(String triedBefore) {
        this.triedBefore = triedBefore;
    }

    public String getGoal3Months() {
        return goal3Months;
    }

    public void setGoal3Months(String goal3Months) {
        this.goal3Months = goal3Months;
    }
}
