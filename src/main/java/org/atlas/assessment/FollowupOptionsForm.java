package org.atlas.assessment;

import jakarta.validation.constraints.NotBlank;

/**
 * Stage 1 of the branch follow-up screen (zero-JS selection of Q1 and Q2 options).
 */
public class FollowupOptionsForm {

    @NotBlank(message = "Please choose an option for question 1.")
    private String q1Option;

    @NotBlank(message = "Please choose an option for question 2.")
    private String q2Option;

    public String getQ1Option() {
        return q1Option;
    }

    public void setQ1Option(String q1Option) {
        this.q1Option = q1Option;
    }

    public String getQ2Option() {
        return q2Option;
    }

    public void setQ2Option(String q2Option) {
        this.q2Option = q2Option;
    }
}
