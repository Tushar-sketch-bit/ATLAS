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
import org.atlas.auth.AuthService;
import org.atlas.auth.User;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssessmentServiceTest {

    private static final Long OWNER_ID = 1L;

    private Map<String, Answer> store;
    private ContentService contentService;
    private ProfileService profileService;
    private AssessmentService assessmentService;

    @BeforeEach
    void setUp() {
        store = new HashMap<>();
        AnswerRepository answerRepository = mock(AnswerRepository.class);
        when(answerRepository.findByOwnerIdAndQuestionId(any(), any())).thenAnswer(inv -> {
            Long ownerId = inv.getArgument(0);
            String key = inv.getArgument(1);
            return Optional.ofNullable(store.get(ownerId + ":" + key));
        });
        when(answerRepository.save(any(Answer.class))).thenAnswer(inv -> {
            Answer answer = inv.getArgument(0);
            store.put(OWNER_ID + ":" + answer.getQuestionId(), answer);
            return answer;
        });

        AuthService authService = mock(AuthService.class);
        when(authService.requireUser(OWNER_ID)).thenReturn(new User("lead@ngo.org", "hash"));

        contentService = new ContentService(new ObjectMapper());
        profileService = mock(ProfileService.class);
        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.of(new NgoProfile()));

        assessmentService = new AssessmentService(answerRepository, contentService, profileService, authService);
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
        assessmentService.saveProblem(OWNER_ID, problemForm);

        assertEquals("UNSURE", assessmentService.getSelectedBranchCode(OWNER_ID));
        assertFalse(assessmentService.isNeedsDiscussion(OWNER_ID));

        UnsureForm unsureForm = new UnsureForm();
        unsureForm.setStopped("Attendance reconciliation stalled");
        unsureForm.setWhereKept("Paper registers and WhatsApp");
        unsureForm.setWhoChanges("One coordinator");
        unsureForm.setBranch("NONE");
        assessmentService.saveUnsure(OWNER_ID, unsureForm);

        assertEquals("NONE", assessmentService.getSelectedBranchCode(OWNER_ID));
        assertTrue(assessmentService.isNeedsDiscussion(OWNER_ID));

        FollowupAnswersForm wrapup = new FollowupAnswersForm();
        wrapup.setTriedBefore("Shared an Excel sheet");
        wrapup.setGoal3Months("One clean weekly list");
        assessmentService.saveFollowupAnswers(OWNER_ID, "NONE", wrapup);

        assertTrue(assessmentService.isFollowupComplete(OWNER_ID));
    }

    @Test
    void buildsEightStepStepperAndTracksSavedRatings() {
        RatingStepForm step1 = new RatingStepForm();
        step1.setR1(4);
        step1.setR2(2);
        step1.setR3(3);
        assessmentService.saveRatingStep(OWNER_ID, 1, step1);

        assertTrue(assessmentService.isRatingStepComplete(OWNER_ID, 1));
        assertFalse(assessmentService.isRatingStepComplete(OWNER_ID, 2));

        StepperModel stepper = assessmentService.buildStepper(OWNER_ID, "step-2");
        assertEquals(8, stepper.getTotalSteps());
        assertEquals(5, stepper.getCurrentNumber());
        assertEquals("Workflows", stepper.getCurrentLabel());
        assertEquals(2, stepper.getCompletedCount()); // profile + step 1
        assertEquals("progress-fill--2", stepper.getProgressClass());
    }
}
