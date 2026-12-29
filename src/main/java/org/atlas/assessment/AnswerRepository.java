package org.atlas.assessment;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnswerRepository extends JpaRepository<Answer, Long> {

    Optional<Answer> findByOwnerIdAndQuestionId(Long ownerId, String questionId);

    List<Answer> findByOwnerIdAndQuestionIdStartingWith(Long ownerId, String prefix);

    List<Answer> findByOwnerId(Long ownerId);

    Optional<Answer> findByIdAndOwnerId(Long id, Long ownerId);
}
