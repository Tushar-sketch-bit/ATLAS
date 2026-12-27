package org.atlas.assessment;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnswerRepository extends JpaRepository<Answer, Long> {

    Optional<Answer> findByQuestionId(String questionId);

    List<Answer> findByQuestionIdStartingWith(String prefix);
}
