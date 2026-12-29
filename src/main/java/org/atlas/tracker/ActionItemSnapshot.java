package org.atlas.tracker;

import java.io.Serializable;
import org.atlas.result.ActionItem;
import org.atlas.result.ActionPriority;
import org.atlas.result.ActionStatus;

/**
 * Immutable, session-serializable snapshot of a tracked action item.
 * Avoids storing detached JPA entities in HttpSession.
 */
public record ActionItemSnapshot(
        Long id,
        String area,
        String title,
        String reason,
        ActionPriority priority,
        String effort,
        ActionStatus status
) implements Serializable {

    public static ActionItemSnapshot fromEntity(ActionItem item) {
        return new ActionItemSnapshot(
                item.getId(),
                item.getArea(),
                item.getTitle(),
                item.getReason(),
                item.getPriority(),
                item.getEffort(),
                item.getStatus()
        );
    }
}
