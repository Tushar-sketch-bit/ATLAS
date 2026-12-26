package org.atlas.profile;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NgoProfileRepository extends JpaRepository<NgoProfile, Long> {

    Optional<NgoProfile> findFirstByOrderByIdAsc();
}
