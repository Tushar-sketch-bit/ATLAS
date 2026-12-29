package org.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.atlas.assessment.Answer;
import org.atlas.assessment.AnswerRepository;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.ContentService;
import org.atlas.assessment.FollowupOptionsForm;
import org.atlas.assessment.ProblemForm;
import org.atlas.assessment.RatingStepForm;
import org.atlas.assessment.UnsureForm;
import org.atlas.auth.AuthService;
import org.atlas.auth.SignupForm;
import org.atlas.auth.User;
import org.atlas.auth.UserRepository;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.NgoProfileRepository;
import org.atlas.profile.ProfileForm;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.atlas.result.ActionItem;
import org.atlas.result.ActionItemRepository;
import org.atlas.result.ActionPriority;
import org.atlas.result.ActionStatus;
import org.atlas.result.AreaScoreView;
import org.atlas.result.ResultService;
import org.atlas.result.ResultSummary;
import org.atlas.tracker.TrackerService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Extended unit tests covering edge cases across auth, profile, assessment, result, and tracker services.
 */
class ComprehensiveUnitTests {

    private static final Long OWNER_ID = 1L;

    @Test
    void authServiceRejectsMultibytePasswordOver72Utf8BytesAndBlankInputs() {
        UserRepository repo = mock(UserRepository.class);
        when(repo.findByEmailIgnoreCase(any())).thenReturn(Optional.empty());
        AuthService auth = new AuthService(repo, new BCryptPasswordEncoder());

        SignupForm longBytes = new SignupForm();
        longBytes.setEmail("coord@ngo.org");
        longBytes.setPassword("é".repeat(40)); // 40 chars, 80 UTF-8 bytes
        longBytes.setConfirmPassword(longBytes.getPassword());
        assertThrows(IllegalArgumentException.class, () -> auth.register(longBytes));

        SignupForm blankEmail = new SignupForm();
        blankEmail.setEmail("   ");
        blankEmail.setPassword("validPass123");
        assertThrows(IllegalArgumentException.class, () -> auth.register(blankEmail));
    }

    @Test
    void profileServiceRejectsNullFormAndBlankSector() {
        NgoProfileRepository repo = mock(NgoProfileRepository.class);
        AuthService authService = mock(AuthService.class);
        ProfileService service = new ProfileService(repo, authService);
        assertThrows(IllegalArgumentException.class, () -> service.save(OWNER_ID, null));

        ProfileForm form = new ProfileForm();
        form.setSector("");
        assertThrows(IllegalArgumentException.class, () -> service.save(OWNER_ID, form));
    }

    @Test
    void assessmentServiceRejectsInvalidBranchesOptionsAndIgnoresOutOfRangeRatings() {
        Map<String, Answer> store = new HashMap<>();
        AnswerRepository repo = mock(AnswerRepository.class);
        when(repo.findByOwnerIdAndQuestionId(any(), any())).thenAnswer(inv ->
                Optional.ofNullable(store.get(inv.getArgument(0) + ":" + inv.getArgument(1))));
        when(repo.save(any(Answer.class))).thenAnswer(inv -> {
            Answer a = inv.getArgument(0);
            store.put(OWNER_ID + ":" + a.getQuestionId(), a);
            return a;
        });
        AuthService authService = mock(AuthService.class);
        when(authService.requireUser(OWNER_ID)).thenReturn(new User("lead@ngo.org", "hash"));
        ContentService content = new ContentService(new ObjectMapper());
        ProfileService profile = mock(ProfileService.class);
        AssessmentService service = new AssessmentService(repo, content, profile, authService);

        ProblemForm badBranch = new ProblemForm();
        badBranch.setRootProblem("Need help");
        badBranch.setBranch("Z");
        assertThrows(IllegalArgumentException.class, () -> service.saveProblem(OWNER_ID, badBranch));

        UnsureForm badUnsure = new UnsureForm();
        badUnsure.setStopped("s");
        badUnsure.setWhereKept("w");
        badUnsure.setWhoChanges("c");
        badUnsure.setBranch("INVALID");
        assertThrows(IllegalArgumentException.class, () -> service.saveUnsure(OWNER_ID, badUnsure));

        FollowupOptionsForm badOpt = new FollowupOptionsForm();
        badOpt.setQ1Option("bad");
        badOpt.setQ2Option("found_late");
        assertThrows(IllegalArgumentException.class, () -> service.saveFollowupOptions(OWNER_ID, "A", badOpt));

        RatingStepForm outOfRange = new RatingStepForm();
        outOfRange.setR1(0);
        outOfRange.setR2(3);
        outOfRange.setR3(6);
        service.saveRatingStep(OWNER_ID, 1, outOfRange);

        assertTrue(service.getRating(OWNER_ID, "tools.1").isEmpty());
        assertEquals(3, service.getRating(OWNER_ID, "tools.2").orElse(-1));
        assertTrue(service.getRating(OWNER_ID, "tools.3").isEmpty());
        assertFalse(service.isRatingStepComplete(OWNER_ID, 1));
    }

    @Test
    void resultServiceHandlesMissingRatingsAndProfileEdgeCasesHonestly() {
        ContentService content = new ContentService(new ObjectMapper());
        AssessmentService assessment = mock(AssessmentService.class);
        ProfileService profileService = mock(ProfileService.class);
        AuthService authService = mock(AuthService.class);
        when(authService.requireUser(OWNER_ID)).thenReturn(new User("lead@ngo.org", "hash"));
        ActionItemRepository repo = mock(ActionItemRepository.class);
        when(repo.findByOwnerId(OWNER_ID)).thenReturn(List.of());
        when(repo.save(any(ActionItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(assessment.getSelectedBranchCode(OWNER_ID)).thenReturn("NONE");
        when(assessment.isNeedsDiscussion(OWNER_ID)).thenReturn(true);
        when(assessment.getRating(eq(OWNER_ID), any())).thenReturn(Optional.empty());

        ResultService service = new ResultService(assessment, content, profileService, repo, authService);
        assertThrows(IllegalStateException.class, () -> service.calculateAndSyncActions(OWNER_ID));

        assertEquals(59, service.calculateAreaScore(3.36));
        assertEquals(60, service.calculateAreaScore(3.40));

        when(assessment.getRating(eq(OWNER_ID), any())).thenReturn(Optional.of(4));
        NgoProfile goodProfile = new NgoProfile();
        goodProfile.setInternet(InternetQuality.GOOD);
        goodProfile.setSmartphones(SmartphoneAccess.MOST);
        goodProfile.setLanguages("   ");
        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.of(goodProfile));

        ResultSummary good = service.calculateAndSyncActions(OWNER_ID);
        assertTrue(good.isNeedsDiscussion());
        assertTrue(good.getActions().get(0).isStrength());
        String surroundings = good.getActions().get(0).getWhatFitsSurroundings();
        assertTrue(surroundings.contains("generally reliable"));
        assertTrue(surroundings.contains("Most staff have smartphones"));
        assertFalse(surroundings.contains("Keep guides, labels, and form prompts clear in:"));

        NgoProfile unknownInternet = new NgoProfile();
        unknownInternet.setInternet(null);
        unknownInternet.setSmartphones(SmartphoneAccess.FEW);
        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.of(unknownInternet));
        String unknownNote = service.calculateAndSyncActions(OWNER_ID).getActions().get(0).getWhatFitsSurroundings();
        assertTrue(unknownNote.contains("not recorded yet"));
        assertFalse(unknownNote.contains("generally reliable"));

        NgoProfile weakProfile = new NgoProfile();
        weakProfile.setInternet(InternetQuality.WEAK);
        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.of(weakProfile));
        when(assessment.getSelectedBranchCode(OWNER_ID)).thenReturn("A");
        when(assessment.isNeedsDiscussion(OWNER_ID)).thenReturn(false);
        when(assessment.getRating(eq(OWNER_ID), any())).thenReturn(Optional.of(5));
        when(assessment.getRating(OWNER_ID, "challenges.1")).thenReturn(Optional.of(1));
        ResultSummary withChallenges = service.calculateAndSyncActions(OWNER_ID);
        String challengeNote = withChallenges.getActions().stream()
                .filter(a -> "challenges".equals(a.getArea()))
                .findFirst().orElseThrow()
                .getWhatFitsSurroundings();
        assertTrue(challengeNote.contains("needs no change to work offline"));
    }

    @Test
    void trackerSummaryUsesHumanOptionLabelsAndSyncsBeforeUpdate() {
        ContentService content = new ContentService(new ObjectMapper());
        ActionItemRepository repo = mock(ActionItemRepository.class);
        ResultService resultService = mock(ResultService.class);
        ProfileService profileService = mock(ProfileService.class);
        AssessmentService assessment = mock(AssessmentService.class);

        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.empty());
        when(assessment.getText(OWNER_ID, AssessmentService.Q_ROOT_PROBLEM)).thenReturn(Optional.of("Marks lost"));
        when(assessment.getSelectedBranchCode(OWNER_ID)).thenReturn("A");
        when(assessment.getText(OWNER_ID, AssessmentService.q1OptionKey("A"))).thenReturn(Optional.of("paper"));
        when(assessment.getText(OWNER_ID, AssessmentService.q1FollowupKey("A"))).thenReturn(Optional.of("Lost weekly"));
        when(assessment.getText(OWNER_ID, AssessmentService.q2OptionKey("A"))).thenReturn(Optional.of("found_late"));
        when(assessment.getText(OWNER_ID, AssessmentService.q2FollowupKey("A"))).thenReturn(Optional.of("Monthly check"));
        when(assessment.getText(OWNER_ID, AssessmentService.Q_UNSURE_STOPPED)).thenReturn(Optional.of("Stalled Friday"));
        when(assessment.getText(OWNER_ID, AssessmentService.Q_UNSURE_WHERE)).thenReturn(Optional.of("Paper"));
        when(assessment.getText(OWNER_ID, AssessmentService.Q_UNSURE_WHO)).thenReturn(Optional.of("One teacher"));
        when(assessment.getText(OWNER_ID, AssessmentService.Q_TRIED_BEFORE)).thenReturn(Optional.of("Folder"));
        when(assessment.getText(OWNER_ID, AssessmentService.Q_GOAL_3MONTHS)).thenReturn(Optional.of("Single sheet"));

        List<AreaScoreView> scores = new ArrayList<>();
        scores.add(new AreaScoreView("workflows", "Workflows", 2.0, 25, false, true, "S", 1, "Strongly disagree"));
        when(resultService.calculateAndSyncActions(OWNER_ID)).thenReturn(
                new ResultSummary(scores, List.of(), "A. Enrolment and attendance", "workflows", false));

        ActionItem item = new ActionItem("workflows");
        item.setTitle("Standard process");
        item.setPriority(ActionPriority.HIGH);
        item.setEffort("Medium");
        item.setStatus(ActionStatus.NOT_STARTED);
        item.setReason("Branch");
        when(repo.findByOwnerId(OWNER_ID)).thenReturn(List.of(item));
        when(repo.findByOwnerIdAndArea(OWNER_ID, "workflows")).thenReturn(Optional.of(item));
        when(repo.save(any(ActionItem.class))).thenAnswer(inv -> inv.getArgument(0));

        TrackerService tracker = new TrackerService(repo, resultService, profileService, assessment, content);
        assertEquals(ActionStatus.IN_PROGRESS,
                tracker.updateStatus(OWNER_ID, null, "  workflows  ", ActionStatus.IN_PROGRESS).getStatus());

        String text = tracker.buildPlainTextSummary(OWNER_ID);
        assertTrue(text.contains("No profile saved."));
        assertTrue(text.contains("[Paper]"));
        assertTrue(text.contains("[Found late]"));
        assertTrue(text.contains("Stalled Friday"));
        assertTrue(text.contains("In progress"));
        assertThrows(IllegalArgumentException.class,
                () -> tracker.updateStatus(OWNER_ID, null, " ", ActionStatus.COMPLETED));
    }
}
