package org.atlas.tracker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.ContentService;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.atlas.result.ActionCardView;
import org.atlas.result.ActionItem;
import org.atlas.result.ActionItemRepository;
import org.atlas.result.ActionPriority;
import org.atlas.result.ActionStatus;
import org.atlas.result.AreaScoreView;
import org.atlas.result.ResultService;
import org.atlas.result.ResultSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class TrackerServiceTest {

    private static final Long OWNER_ID = 1L;

    private ActionItemRepository actionItemRepository;
    private ResultService resultService;
    private ProfileService profileService;
    private AssessmentService assessmentService;
    private ContentService contentService;
    private TrackerService trackerService;

    @BeforeEach
    void setUp() {
        actionItemRepository = mock(ActionItemRepository.class);
        resultService = mock(ResultService.class);
        profileService = mock(ProfileService.class);
        assessmentService = mock(AssessmentService.class);
        contentService = new ContentService(new ObjectMapper());

        trackerService = new TrackerService(
                actionItemRepository, resultService, profileService, assessmentService, contentService);
    }

    @Test
    void updatesStatusForOwnedActionAndRejectsUnknownOrUnownedIds() {
        ActionItem item = new ActionItem("workflows");
        item.setTitle("Write one standard process");
        item.setPriority(ActionPriority.HIGH);
        item.setEffort("Medium");
        item.setReason("Chosen branch");

        when(actionItemRepository.findByOwnerIdAndArea(OWNER_ID, "workflows")).thenReturn(Optional.of(item));
        when(actionItemRepository.findByIdAndOwnerId(99L, OWNER_ID)).thenReturn(Optional.empty());
        when(actionItemRepository.save(any(ActionItem.class))).thenAnswer(inv -> inv.getArgument(0));

        ActionItem updated = trackerService.updateStatus(OWNER_ID, null, "workflows", ActionStatus.COMPLETED);
        assertEquals(ActionStatus.COMPLETED, updated.getStatus());

        when(actionItemRepository.findByOwnerIdAndArea(OWNER_ID, "unknown")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class,
                () -> trackerService.updateStatus(OWNER_ID, null, "unknown", ActionStatus.IN_PROGRESS));

        assertThrows(AccessDeniedException.class,
                () -> trackerService.updateStatus(OWNER_ID, 99L, "workflows", ActionStatus.IN_PROGRESS));
    }

    @Test
    void buildsPlainTextSummaryContainingAllRequiredSections() {
        NgoProfile profile = new NgoProfile();
        profile.setName("Udaan Learning Collective");
        profile.setSize("6-15 staff");
        profile.setLocation("Wardha");
        profile.setSector("education");
        profile.setInternet(InternetQuality.WEAK);
        profile.setSmartphones(SmartphoneAccess.FEW);
        profile.setLanguages("Marathi, Hindi");
        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.of(profile));

        when(assessmentService.getText(OWNER_ID, AssessmentService.Q_ROOT_PROBLEM))
                .thenReturn(Optional.of("Attendance registers get lost"));
        when(assessmentService.getSelectedBranchCode(OWNER_ID)).thenReturn("A");
        when(assessmentService.getText(OWNER_ID, AssessmentService.q1OptionKey("A"))).thenReturn(Optional.of("paper"));
        when(assessmentService.getText(OWNER_ID, AssessmentService.q1FollowupKey("A"))).thenReturn(Optional.of("Coordinator types it"));
        when(assessmentService.getText(OWNER_ID, AssessmentService.q2OptionKey("A"))).thenReturn(Optional.of("found_late"));
        when(assessmentService.getText(OWNER_ID, AssessmentService.q2FollowupKey("A"))).thenReturn(Optional.of("Checked monthly"));
        when(assessmentService.getText(OWNER_ID, AssessmentService.Q_TRIED_BEFORE)).thenReturn(Optional.of("WhatsApp photos"));
        when(assessmentService.getText(OWNER_ID, AssessmentService.Q_GOAL_3MONTHS)).thenReturn(Optional.of("Weekly clean sheet"));

        List<AreaScoreView> scores = List.of(
                new AreaScoreView("workflows", "Workflows", 2.0, 25, false, true, "Stmt", 1, "Strongly disagree")
        );
        List<ActionCardView> cards = List.of();
        ResultSummary summary = new ResultSummary(scores, cards, "A. Enrolment and attendance", "workflows", false);
        when(resultService.calculateAndSyncActions(OWNER_ID)).thenReturn(summary);

        ActionItem action = new ActionItem("workflows");
        action.setTitle("Write one standard process with a simple form");
        action.setPriority(ActionPriority.HIGH);
        action.setEffort("Medium");
        action.setStatus(ActionStatus.IN_PROGRESS);
        action.setReason("Chosen problem branch");
        when(actionItemRepository.findByOwnerId(OWNER_ID)).thenReturn(List.of(action));

        String text = trackerService.buildPlainTextSummary(OWNER_ID);

        assertTrue(text.contains("Udaan Learning Collective"));
        assertTrue(text.contains("Attendance registers get lost"));
        assertTrue(text.contains("A. Enrolment and attendance"));
        assertTrue(text.contains("needsDiscussion: false"));
        assertTrue(text.contains("Coordinator types it"));
        assertTrue(text.contains("Weekly clean sheet"));
        assertTrue(text.contains("Illustrative, not validated"));
        assertTrue(text.contains("In progress"));
    }
}
