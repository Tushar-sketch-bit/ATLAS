package org.atlas.assessment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssessmentServiceTest {

    private Map<String, Answer> store;
    private ContentService contentService;
    private ProfileService profileService;
    private AssessmentService assessmentService;

    @BeforeEach
    void setUp() {
        store = new HashMap<>();
        AnswerRepository answerRepository = mock(AnswerRepository.class);
        when(answerRepository.findByQuestionId(any())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return Optional.ofNullable(store.get(key));
        });
        when(answerRepository.save(any(Answer.class))).thenAnswer(inv -> {
            Answer answer = inv.getArgument(0);
            store.put(answer.getQuestionId(), answer);
            return answer;
        });

        contentService = new ContentService(new ObjectMapper());
        profileService = mock(ProfileService.class);
        when(profileService.findProfile()).thenReturn(Optional.of(new NgoProfile()));

        assessmentService = new AssessmentService(answerRepository, contentService, profileService);
    }

    @Test
    void loadsEducationContentWithFourBranchesAndFiveRatingSteps() {
        EducationContent content = contentService.getContent();
        assertEquals(4, content.getBranches().size());
        assertEquals(5, content.getRatingSteps().size());
        assertEquals(3, content.getUnsureQuestions().size());
        assertEquals(5, content.getScale().size());
        assertEquals(5, content.getActions().size());
        assertTrue(content.getRatingSteps().stream().allMatch(s -> s.getQuestions().size() == 3));
    }

    @Test
    void handlesUnsurePathAndSetsNeedsDiscussionFlag() {
        ProblemForm problemForm = new ProblemForm();
        problemForm.setRootProblem("Reports keep disagreeing");
        problemForm.setBranch("UNSURE");
        assessmentService.saveProblem(problemForm);

        assertEquals("UNSURE", assessmentService.getSelectedBranchCode());
        assertFalse(assessmentService.isNeedsDiscussion());

        UnsureForm unsureForm = new UnsureForm();
        unsureForm.setStopped("Attendance reconciliation stalled");
        unsureForm.setWhereKept("Paper registers and WhatsApp");
        unsureForm.setWhoChanges("One coordinator");
        unsureForm.setBranch("NONE");
        assessmentService.saveUnsure(unsureForm);

        assertEquals("NONE", assessmentService.getSelectedBranchCode());
        assertTrue(assessmentService.isNeedsDiscussion());

        FollowupAnswersForm wrapup = new FollowupAnswersForm();
        wrapup.setTriedBefore("Shared an Excel sheet");
        wrapup.setGoal3Months("One clean weekly list");
        assessmentService.saveFollowupAnswers("NONE", wrapup);

        assertTrue(assessmentService.isFollowupComplete());
    }

    @Test
    void buildsEightStepStepperAndTracksSavedRatings() {
        RatingStepForm step1 = new RatingStepForm();
        step1.setR1(4);
        step1.setR2(2);
        step1.setR3(3);
        assessmentService.saveRatingStep(1, step1);

        assertTrue(assessmentService.isRatingStepComplete(1));
        assertFalse(assessmentService.isRatingStepComplete(2));

        StepperModel stepper = assessmentService.buildStepper("step-2");
        assertEquals(8, stepper.getTotalSteps());
        assertEquals(5, stepper.getCurrentNumber());
        assertEquals("Workflows", stepper.getCurrentLabel());
        assertEquals(2, stepper.getCompletedCount()); // profile + step 1
        assertEquals("progress-fill--2", stepper.getProgressClass());
    }
}
