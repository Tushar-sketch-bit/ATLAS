package org.atlas.result;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionItemRepository extends JpaRepository<ActionItem, Long> {

    List<ActionItem> findByOwnerId(Long ownerId);

    Optional<ActionItem> findByOwnerIdAndArea(Long ownerId, String area);

    Optional<ActionItem> findByIdAndOwnerId(Long id, Long ownerId);
}
