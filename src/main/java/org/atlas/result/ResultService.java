package org.atlas.result;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.ContentService;
import org.atlas.assessment.EducationContent;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes illustrative area scores (0-100), selects exactly 3 prioritized actions,
 * and rebuilds persisted ActionItem rows while keeping status for areas that remain.
 */
@Service
public class ResultService {

    public static final int STRENGTH_THRESHOLD = 60;
    public static final int MAX_ACTIONS = 3;

    private final AssessmentService assessmentService;
    private final ContentService contentService;
    private final ProfileService profileService;
    private final ActionItemRepository actionItemRepository;

    public ResultService(AssessmentService assessmentService,
                         ContentService contentService,
                         ProfileService profileService,
                         ActionItemRepository actionItemRepository) {
        this.assessmentService = assessmentService;
        this.contentService = contentService;
        this.profileService = profileService;
        this.actionItemRepository = actionItemRepository;
    }

    /**
     * Exact spec formula: round((average - 1) * 25), clamped to 0..100.
     */
    public int calculateAreaScore(double average) {
        int raw = (int) Math.round((average - 1.0) * 25.0);
        return Math.max(0, Math.min(100, raw));
    }

    /**
     * Picks exactly 3 areas:
     * 1. Selected branch area first (when provided and not needsDiscussion).
     * 2. Lowest scores from the remaining areas, breaking ties via education.json tieOrder.
     */
    public List<AreaScoreView> selectTopAreas(List<AreaScoreView> scores,
                                              String priorityArea,
                                              List<String> tieOrder) {
        Map<String, Integer> tieRank = new HashMap<>();
        for (int i = 0; i < tieOrder.size(); i++) {
            tieRank.put(tieOrder.get(i), i);
        }

        List<AreaScoreView> chosen = new ArrayList<>();
        Set<String> pickedAreas = new HashSet<>();

        if (priorityArea != null && !priorityArea.isBlank()) {
            scores.stream()
                    .filter(item -> priorityArea.equals(item.getArea()))
                    .findFirst()
                    .ifPresent(item -> {
                        chosen.add(item);
                        pickedAreas.add(item.getArea());
                    });
        }

        Comparator<AreaScoreView> byScoreThenTie = Comparator
                .comparingInt(AreaScoreView::getScore)
                .thenComparingInt(item -> tieRank.getOrDefault(item.getArea(), Integer.MAX_VALUE));

        scores.stream()
                .filter(item -> !pickedAreas.contains(item.getArea()))
                .sorted(byScoreThenTie)
                .forEach(item -> {
                    if (chosen.size() < MAX_ACTIONS) {
                        chosen.add(item);
                        pickedAreas.add(item.getArea());
                    }
                });

        return chosen;
    }

    /**
     * Returns the first incomplete URL path if the user has not finished the questionnaire.
     */
    @Transactional(readOnly = true)
    public Optional<String> findFirstIncompleteStep() {
        if (!assessmentService.isRootProblemComplete()) {
            return Optional.of("/assessment/problem");
        }
        if (!assessmentService.isFollowupComplete()) {
            String branch = assessmentService.getSelectedBranchCode();
            if (AssessmentService.BRANCH_UNSURE.equals(branch)) {
                return Optional.of("/assessment/problem/not-sure");
            }
            return Optional.of("/assessment/problem/followup");
        }
        for (int step = 1; step <= contentService.getTotalRatingSteps(); step++) {
            if (!assessmentService.isRatingStepComplete(step)) {
                return Optional.of("/assessment/step/" + step);
            }
        }
        return Optional.empty();
    }

    /**
     * Computes all 5 area scores, rebuilds the 3 ActionItem rows (preserving status
     * for any area that stays), and returns the full view model.
     */
    @Transactional
    public ResultSummary calculateAndSyncActions() {
        EducationContent content = contentService.getContent();
        String branchCode = assessmentService.getSelectedBranchCode();
        boolean needsDiscussion = assessmentService.isNeedsDiscussion()
                || AssessmentService.BRANCH_NONE.equals(branchCode);

        Optional<EducationContent.Branch> branchOpt = needsDiscussion
                ? Optional.empty()
                : contentService.findBranch(branchCode);
        String priorityArea = branchOpt.map(EducationContent.Branch::getArea).orElse(null);
        String selectedBranchLabel = branchOpt.map(EducationContent.Branch::getLabel)
                .orElse("No priority branch (needs discussion)");

        List<AreaScoreView> areaScores = computeAllScores(content, priorityArea);
        List<AreaScoreView> selectedAreas = selectTopAreas(areaScores, priorityArea, content.getTieOrder());

        Map<String, ActionItem> existingByArea = new HashMap<>();
        for (ActionItem item : actionItemRepository.findAll()) {
            existingByArea.put(item.getArea(), item);
        }

        Set<String> keepAreas = new HashSet<>();
        for (AreaScoreView chosen : selectedAreas) {
            keepAreas.add(chosen.getArea());
        }

        // Remove stale actions whose areas fell out of the top 3
        for (ActionItem existing : existingByArea.values()) {
            if (!keepAreas.contains(existing.getArea())) {
                actionItemRepository.delete(existing);
            }
        }

        NgoProfile profile = profileService.findProfile().orElse(null);
        ActionPriority[] priorities = { ActionPriority.HIGH, ActionPriority.MEDIUM, ActionPriority.LOW };
        List<ActionCardView> actionCards = new ArrayList<>();

        for (int i = 0; i < selectedAreas.size() && i < MAX_ACTIONS; i++) {
            AreaScoreView areaScore = selectedAreas.get(i);
            EducationContent.ActionRule rule = content.getActions().get(areaScore.getArea());
            ActionPriority priority = priorities[i];

            String whatYouToldUs = "\"" + areaScore.getLowestStatement() + "\" ("
                    + areaScore.getLowestRating() + "/5 — " + areaScore.getLowestRatingLabel() + ")";
            String whatFitsSurroundings = buildSurroundingsText(rule, profile);

            String reason = buildStoredReason(areaScore, whatYouToldUs);
            ActionItem item = existingByArea.getOrDefault(areaScore.getArea(), new ActionItem(areaScore.getArea()));
            // Preserve existing status when rebuilding for the same area
            if (item.getStatus() == null) {
                item.setStatus(ActionStatus.NOT_STARTED);
            }
            item.setTitle(rule.getTitle());
            item.setReason(reason);
            item.setPriority(priority);
            item.setEffort(rule.getEffort());
            ActionItem saved = actionItemRepository.save(item);

            actionCards.add(new ActionCardView(
                    areaScore.getArea(),
                    rule.getLabel(),
                    saved.getTitle(),
                    saved.getPriority(),
                    saved.getEffort(),
                    saved.getStatus(),
                    areaScore.getScore(),
                    areaScore.isStrength(),
                    areaScore.isPriorityBranch(),
                    whatYouToldUs,
                    rule.getUnknownInsight(),
                    whatFitsSurroundings,
                    rule.getHowWeHelp()
            ));
        }

        return new ResultSummary(areaScores, actionCards, selectedBranchLabel, priorityArea, needsDiscussion);
    }

    private List<AreaScoreView> computeAllScores(EducationContent content, String priorityArea) {
        Map<Integer, String> scaleLabels = new HashMap<>();
        for (EducationContent.ScaleOption opt : content.getScale()) {
            scaleLabels.put(opt.getValue(), opt.getLabel());
        }

        List<AreaScoreView> scores = new ArrayList<>();
        for (EducationContent.RatingStep step : content.getRatingSteps()) {
            int sum = 0;
            int count = 0;
            String lowestStatement = "";
            int lowestRating = Integer.MAX_VALUE;

            for (EducationContent.RatingQuestion question : step.getQuestions()) {
                int rating = assessmentService.getRating(question.getId()).orElse(1);
                sum += rating;
                count++;
                if (rating < lowestRating) {
                    lowestRating = rating;
                    lowestStatement = question.getText();
                }
            }

            double average = count == 0 ? 1.0 : (double) sum / count;
            int score = calculateAreaScore(average);
            boolean strength = score >= STRENGTH_THRESHOLD;
            boolean isPriorityBranch = step.getArea().equals(priorityArea);

            scores.add(new AreaScoreView(
                    step.getArea(),
                    step.getTitle(),
                    average,
                    score,
                    strength,
                    isPriorityBranch,
                    lowestStatement,
                    lowestRating == Integer.MAX_VALUE ? 1 : lowestRating,
                    scaleLabels.getOrDefault(lowestRating, "")
            ));
        }

        return scores;
    }

    private String buildSurroundingsText(EducationContent.ActionRule rule, NgoProfile profile) {
        List<String> notes = new ArrayList<>();

        if (profile != null && profile.getInternet() == InternetQuality.WEAK) {
            String adjustment = rule.getWeakInternetAdjustment();
            if ("No change".equalsIgnoreCase(adjustment)) {
                notes.add("Internet is weak, though this action needs no change to work offline.");
            } else {
                notes.add("Because internet is weak: " + adjustment + ".");
            }
        } else {
            notes.add("Your internet is generally reliable, so simple shared tools can work alongside regular backups.");
        }

        if (profile != null && profile.getSmartphones() == SmartphoneAccess.FEW) {
            notes.add("Few staff have smartphones, so keep daily recording usable on shared devices or paper first.");
        } else if (profile != null && profile.getSmartphones() == SmartphoneAccess.MOST) {
            notes.add("Most staff have smartphones, so lightweight mobile-friendly forms can fit daily routines.");
        }

        if (profile != null && profile.getLanguages() != null && !profile.getLanguages().isBlank()) {
            notes.add("Keep guides, labels, and form prompts clear in: " + profile.getLanguages().trim() + ".");
        }

        return String.join(" ", notes);
    }

    private String buildStoredReason(AreaScoreView areaScore, String whatYouToldUs) {
        String prefix = areaScore.isPriorityBranch() ? "Chosen problem branch. " : "";
        String strengthNote = areaScore.isStrength()
                ? "This action maintains or improves an existing strength (" + areaScore.getScore() + "/100). "
                : "Area to improve (" + areaScore.getScore() + "/100). ";
        return prefix + strengthNote + "Lowest statement: " + whatYouToldUs;
    }
}
