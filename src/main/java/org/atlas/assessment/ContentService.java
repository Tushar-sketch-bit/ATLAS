package org.atlas.assessment;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * Loads the education sector content JSON once on startup.
 */
@Service
public class ContentService {

    private static final String CONTENT_PATH = "content/education.json";
    private final EducationContent content;

    public ContentService(ObjectMapper objectMapper) {
        this.content = loadContent(objectMapper);
    }

    private EducationContent loadContent(ObjectMapper objectMapper) {
        ClassPathResource resource = new ClassPathResource(CONTENT_PATH);
        try (InputStream stream = resource.getInputStream()) {
            return objectMapper.readValue(stream, EducationContent.class);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load " + CONTENT_PATH, ex);
        }
    }

    public EducationContent getContent() {
        return content;
    }

    public Optional<EducationContent.Branch> findBranch(String code) {
        if (code == null) {
            return Optional.empty();
        }
        return content.getBranches().stream()
                .filter(branch -> branch.getCode().equalsIgnoreCase(code.trim()))
                .findFirst();
    }

    public Optional<EducationContent.RatingStep> findRatingStep(int step) {
        return content.getRatingSteps().stream()
                .filter(item -> item.getStep() == step)
                .findFirst();
    }

    public int getTotalRatingSteps() {
        return content.getRatingSteps().size();
    }

    public Optional<EducationContent.BranchOption> findOption(EducationContent.BranchQuestion question, String value) {
        if (question == null || value == null) {
            return Optional.empty();
        }
        return question.getOptions().stream()
                .filter(opt -> opt.getValue().equals(value))
                .findFirst();
    }
}
