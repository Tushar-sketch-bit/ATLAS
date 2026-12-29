package org.atlas.tracker;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.atlas.result.ActionStatus;

/**
 * Form DTO for updating one action's status on /tracker.
 * Optional actionId lets the server reject tampered cross-user IDs explicitly.
 */
public class TrackerStatusForm {

    private Long actionId;

    @NotBlank(message = "Action area is required.")
    private String area;

    @NotNull(message = "Please choose a status.")
    private ActionStatus status;

    public Long getActionId() {
        return actionId;
    }

    public void setActionId(Long actionId) {
        this.actionId = actionId;
    }

    public String getArea() {
        return area;
    }

    public void setArea(String area) {
        this.area = area;
    }

    public ActionStatus getStatus() {
        return status;
    }

    public void setStatus(ActionStatus status) {
        this.status = status;
    }
}
