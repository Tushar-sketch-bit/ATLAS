package org.atlas.assessment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Form DTO for the "I am not sure" diagnostic screen.
 */
public class UnsureForm {

    @NotBlank(message = "Please share where work stopped or repeated last week.")
    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String stopped;

    @NotBlank(message = "Please share where you keep this information.")
    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String whereKept;

    @NotBlank(message = "Please share who changes this information.")
    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String whoChanges;

    @NotBlank(message = "Please pick a branch, or choose to continue without a priority branch.")
    private String branch;

    public String getStopped() {
        return stopped;
    }

    public void setStopped(String stopped) {
        this.stopped = stopped;
    }

    public String getWhereKept() {
        return whereKept;
    }

    public void setWhereKept(String whereKept) {
        this.whereKept = whereKept;
    }

    public String getWhoChanges() {
        return whoChanges;
    }

    public void setWhoChanges(String whoChanges) {
        this.whoChanges = whoChanges;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }
}
