package org.atlas.assessment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Form DTO for the root problem tree screen (/assessment/problem).
 */
public class ProblemForm {

    @NotBlank(message = "Please describe the first problem you want to solve.")
    @Size(max = 1000, message = "Please keep your answer within 1000 characters.")
    private String rootProblem;

    @NotBlank(message = "Please pick a branch, or select \"I am not sure\".")
    private String branch;

    public String getRootProblem() {
        return rootProblem;
    }

    public void setRootProblem(String rootProblem) {
        this.rootProblem = rootProblem;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }
}
