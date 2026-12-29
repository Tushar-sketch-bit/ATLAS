package org.atlas.result;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.ContentService;
import org.atlas.auth.AuthService;
import org.atlas.auth.User;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ResultServiceTest {

    private static final Long OWNER_ID = 1L;

    private ContentService contentService;
    private AssessmentService assessmentService;
    private ProfileService profileService;
    private Map<String, ActionItem> savedItems;
    private ResultService resultService;

    @BeforeEach
    void setUp() {
        contentService = new ContentService(new ObjectMapper());
        assessmentService = mock(AssessmentService.class);
        profileService = mock(ProfileService.class);
        savedItems = new HashMap<>();

        ActionItemRepository repository = mock(ActionItemRepository.class);
        when(repository.findByOwnerId(OWNER_ID)).thenAnswer(inv -> new ArrayList<>(savedItems.values()));
        when(repository.save(any(ActionItem.class))).thenAnswer(inv -> {
            ActionItem item = inv.getArgument(0);
            savedItems.put(item.getArea(), item);
            return item;
        });

        AuthService authService = mock(AuthService.class);
        when(authService.requireUser(OWNER_ID)).thenReturn(new User("lead@ngo.org", "hash"));

        NgoProfile profile = new NgoProfile();
        profile.setInternet(InternetQuality.WEAK);
        profile.setSmartphones(SmartphoneAccess.FEW);
        profile.setLanguages("Hindi, Marathi");
        when(profileService.findProfile(OWNER_ID)).thenReturn(Optional.of(profile));

        resultService = new ResultService(assessmentService, contentService, profileService, repository, authService);
    }

    @Test
    void calculatesScoreFormulaAndBounds() {
        assertEquals(0, resultService.calculateAreaScore(1.0));
        assertEquals(50, resultService.calculateAreaScore(3.0));
        assertEquals(60, resultService.calculateAreaScore(3.4));
        assertEquals(100, resultService.calculateAreaScore(5.0));
        assertEquals(0, resultService.calculateAreaScore(0.5));
        assertEquals(100, resultService.calculateAreaScore(5.5));
    }

    @Test
    void breaksTiesUsingExactSpecOrderWithNoBranch() {
        List<AreaScoreView> tied = List.of(
                scoreView("challenges", 50, false),
                scoreView("skills", 50, false),
                scoreView("tools", 50, false),
                scoreView("workflows", 50, false),
                scoreView("data", 50, false)
        );

        List<AreaScoreView> picked = resultService.selectTopAreas(
                tied, null, contentService.getContent().getTieOrder());

        assertEquals(3, picked.size());
        assertEquals("data", picked.get(0).getArea());
        assertEquals("workflows", picked.get(1).getArea());
        assertEquals("tools", picked.get(2).getArea());
    }

    @Test
    void putsChosenBranchFirstEvenWhenItScoresHighAndLimitsToThree() {
        List<AreaScoreView> scores = List.of(
                scoreView("tools", 25, false),
                scoreView("workflows", 85, true),
                scoreView("data", 40, false),
                scoreView("skills", 75, false),
                scoreView("challenges", 50, false)
        );

        List<AreaScoreView> picked = resultService.selectTopAreas(
                scores, "workflows", contentService.getContent().getTieOrder());

        assertEquals(3, picked.size());
        assertEquals("workflows", picked.get(0).getArea());
        assertTrue(picked.get(0).isStrength());
        assertEquals("tools", picked.get(1).getArea());
        assertEquals("data", picked.get(2).getArea());
    }

    @Test
    void rebuildsActionsWhilePreservingStatusForStayingAreas() {
        when(assessmentService.getSelectedBranchCode(OWNER_ID)).thenReturn("A"); // workflows
        when(assessmentService.isNeedsDiscussion(OWNER_ID)).thenReturn(false);

        when(assessmentService.getRating(eq(OWNER_ID), any())).thenReturn(Optional.of(2));

        ResultSummary first = resultService.calculateAndSyncActions(OWNER_ID);
        assertEquals(3, first.getActions().size());
        assertEquals(ActionPriority.HIGH, first.getActions().get(0).getPriority());
        assertEquals("workflows", first.getActions().get(0).getArea());
        assertTrue(first.getActions().get(0).getWhatFitsSurroundings().contains("paper form"));
        assertTrue(first.getActions().get(0).getWhatFitsSurroundings().contains("Hindi, Marathi"));

        savedItems.get("workflows").setStatus(ActionStatus.IN_PROGRESS);
        when(assessmentService.getSelectedBranchCode(OWNER_ID)).thenReturn("D"); // data

        ResultSummary rebuilt = resultService.calculateAndSyncActions(OWNER_ID);
        assertEquals(3, rebuilt.getActions().size());
        assertEquals("data", rebuilt.getActions().get(0).getArea());
        assertEquals(ActionStatus.NOT_STARTED, rebuilt.getActions().get(0).getStatus());
        assertEquals("workflows", rebuilt.getActions().get(1).getArea());
        assertEquals(ActionStatus.IN_PROGRESS, rebuilt.getActions().get(1).getStatus());
        assertFalse(rebuilt.isNeedsDiscussion());
    }

    private AreaScoreView scoreView(String area, int score, boolean branch) {
        return new AreaScoreView(area, area, 1.0 + score / 25.0, score, score >= 60, branch, "stmt", 2, "Disagree");
    }
}
