package org.atlas.result;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionItemRepository extends JpaRepository<ActionItem, Long> {

    Optional<ActionItem> findByArea(String area);
}
