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
import org.atlas.auth.AuthService;
import org.atlas.auth.User;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Computes illustrative area scores (0-100), selects exactly 3 prioritized actions,
 * and rebuilds persisted ActionItem rows per owner while keeping status for staying areas.
 */
@Service
public class ResultService {

    public static final int STRENGTH_THRESHOLD = 60;
    public static final int MAX_ACTIONS = 3;
    private static final int LOCK_STRIPES = 64;

    private final AssessmentService assessmentService;
    private final ContentService contentService;
    private final ProfileService profileService;
    private final ActionItemRepository actionItemRepository;
    private final AuthService authService;
    private final TransactionTemplate transactionTemplate;
    private final Object[] locks = createLocks();

    /** Convenience constructor retained for unit tests without a transaction manager. */
    public ResultService(AssessmentService assessmentService,
                         ContentService contentService,
                         ProfileService profileService,
                         ActionItemRepository actionItemRepository,
                         AuthService authService) {
        this(assessmentService, contentService, profileService, actionItemRepository, authService, null);
    }

    @Autowired
    public ResultService(AssessmentService assessmentService,
                         ContentService contentService,
                         ProfileService profileService,
                         ActionItemRepository actionItemRepository,
                         AuthService authService,
                         PlatformTransactionManager transactionManager) {
        this.assessmentService = assessmentService;
        this.contentService = contentService;
        this.profileService = profileService;
        this.actionItemRepository = actionItemRepository;
        this.authService = authService;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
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
     * Returns the first incomplete URL path for this owner if they have not finished the questionnaire.
     */
    @Transactional(readOnly = true)
    public Optional<String> findFirstIncompleteStep(Long ownerId) {
        return assessmentService.findFirstIncompleteAssessmentStep(ownerId);
    }

    /**
     * Computes all 5 area scores, rebuilds the owner's 3 ActionItem rows (preserving status
     * for any area that stays), and returns the full view model.
     */
    public ResultSummary calculateAndSyncActions(Long ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Owner account is required.");
        }
        synchronized (lockFor(ownerId)) {
            if (transactionTemplate == null) {
                return calculateAndSyncInsideTransaction(ownerId);
            }
            return transactionTemplate.execute(status -> calculateAndSyncInsideTransaction(ownerId));
        }
    }

    private ResultSummary calculateAndSyncInsideTransaction(Long ownerId) {
        User owner = authService.requireUser(ownerId);
        EducationContent content = contentService.getContent();
        String branchCode = assessmentService.getSelectedBranchCode(ownerId);
        boolean needsDiscussion = assessmentService.isNeedsDiscussion(ownerId)
                || AssessmentService.BRANCH_NONE.equals(branchCode);

        Optional<EducationContent.Branch> branchOpt = needsDiscussion
                ? Optional.empty()
                : contentService.findBranch(branchCode);
        String priorityArea = branchOpt.map(EducationContent.Branch::getArea).orElse(null);
        String selectedBranchLabel = branchOpt.map(EducationContent.Branch::getLabel)
                .orElse("No priority branch (needs discussion)");

        List<AreaScoreView> areaScores = computeAllScores(ownerId, content, priorityArea);
        List<AreaScoreView> selectedAreas = selectTopAreas(areaScores, priorityArea, content.getTieOrder());

        Map<String, ActionItem> existingByArea = new HashMap<>();
        for (ActionItem item : actionItemRepository.findByOwnerId(ownerId)) {
            existingByArea.put(item.getArea(), item);
        }

        Set<String> keepAreas = new HashSet<>();
        for (AreaScoreView chosen : selectedAreas) {
            keepAreas.add(chosen.getArea());
        }

        // Remove stale actions belonging to this owner whose areas fell out of the top 3
        List<ActionItem> toDelete = new ArrayList<>();
        for (ActionItem existing : existingByArea.values()) {
            if (!keepAreas.contains(existing.getArea())) {
                toDelete.add(existing);
            }
        }
        if (!toDelete.isEmpty()) {
            actionItemRepository.deleteAll(toDelete);
            actionItemRepository.flush();
        }

        NgoProfile profile = profileService.findProfile(ownerId).orElse(null);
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
            ActionItem item = existingByArea.getOrDefault(areaScore.getArea(), new ActionItem(owner, areaScore.getArea()));
            if (item.getOwner() == null) {
                item.setOwner(owner);
            }
            if (item.getStatus() == null) {
                item.setStatus(ActionStatus.NOT_STARTED);
            }
            item.setTitle(rule.getTitle());
            item.setReason(reason);
            item.setPriority(priority);
            item.setEffort(rule.getEffort());
            ActionItem saved = actionItemRepository.save(item);
            actionItemRepository.flush();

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

    private List<AreaScoreView> computeAllScores(Long ownerId, EducationContent content, String priorityArea) {
        Map<Integer, String> scaleLabels = new HashMap<>();
        for (EducationContent.ScaleOption opt : content.getScale()) {
            scaleLabels.put(opt.getValue(), opt.getLabel());
        }

        List<AreaScoreView> scores = new ArrayList<>();
        for (EducationContent.RatingStep step : content.getRatingSteps()) {
            if (step.getQuestions() == null || step.getQuestions().isEmpty()) {
                throw new IllegalStateException("Rating step " + step.getStep() + " has no statements configured.");
            }
            int sum = 0;
            int count = 0;
            String lowestStatement = "";
            int lowestRating = Integer.MAX_VALUE;

            for (EducationContent.RatingQuestion question : step.getQuestions()) {
                int rating = assessmentService.getRating(ownerId, question.getId())
                        .orElseThrow(() -> new IllegalStateException("Assessment ratings are incomplete."));
                sum += rating;
                count++;
                if (rating < lowestRating) {
                    lowestRating = rating;
                    lowestStatement = question.getText();
                }
            }

            double average = (double) sum / count;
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
                    lowestRating,
                    scaleLabels.getOrDefault(lowestRating, "")
            ));
        }

        return scores;
    }

    private String buildSurroundingsText(EducationContent.ActionRule rule, NgoProfile profile) {
        if (profile == null) {
            return "No NGO profile saved yet — add your internet reliability, smartphone access, and working languages in Profile for context-specific guidance.";
        }

        List<String> notes = new ArrayList<>();

        if (profile.getInternet() == InternetQuality.WEAK) {
            String adjustment = rule.getWeakInternetAdjustment();
            if ("No change".equalsIgnoreCase(adjustment)) {
                notes.add("Internet is weak, though this action needs no change to work offline.");
            } else {
                notes.add("Because internet is weak: " + adjustment + ".");
            }
        } else if (profile.getInternet() == InternetQuality.GOOD) {
            notes.add("Your internet is generally reliable, so simple shared tools can work alongside regular backups.");
        } else {
            notes.add("Internet reliability is not recorded yet — update your profile to confirm offline needs.");
        }

        if (profile.getSmartphones() == SmartphoneAccess.FEW) {
            notes.add("Few staff have smartphones, so keep daily recording usable on shared devices or paper first.");
        } else if (profile.getSmartphones() == SmartphoneAccess.MOST) {
            notes.add("Most staff have smartphones, so lightweight mobile-friendly forms can fit daily routines.");
        }

        if (profile.getLanguages() != null && !profile.getLanguages().isBlank()) {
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

    private Object lockFor(Long ownerId) {
        return locks[Math.floorMod(ownerId.hashCode(), locks.length)];
    }

    private static Object[] createLocks() {
        Object[] arr = new Object[LOCK_STRIPES];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = new Object();
        }
        return arr;
    }
}
