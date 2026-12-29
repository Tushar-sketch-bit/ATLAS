package org.atlas.assessment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.atlas.auth.AuthService;
import org.atlas.auth.User;
import org.atlas.profile.ProfileService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manages problem-tree answers, 1-5 rating steps, and stepper progress,
 * strictly isolated per owner account.
 */
@Service
public class AssessmentService {

    public static final String Q_ROOT_PROBLEM = "tree.root_problem";
    public static final String Q_BRANCH = "tree.branch";
    public static final String Q_NEEDS_DISCUSSION = "tree.needs_discussion";
    public static final String Q_UNSURE_STOPPED = "tree.unsure.stopped";
    public static final String Q_UNSURE_WHERE = "tree.unsure.where";
    public static final String Q_UNSURE_WHO = "tree.unsure.who";
    public static final String Q_TRIED_BEFORE = "tree.tried_before";
    public static final String Q_GOAL_3MONTHS = "tree.goal_3months";

    public static final String BRANCH_UNSURE = "UNSURE";
    public static final String BRANCH_NONE = "NONE";

    private static final int LOCK_STRIPES = 64;

    private final AnswerRepository answerRepository;
    private final ContentService contentService;
    private final ProfileService profileService;
    private final AuthService authService;
    private final TransactionTemplate transactionTemplate;
    private final Object[] locks = createLocks();

    /** Convenience constructor retained for unit tests without a transaction manager. */
    public AssessmentService(AnswerRepository answerRepository,
                             ContentService contentService,
                             ProfileService profileService,
                             AuthService authService) {
        this(answerRepository, contentService, profileService, authService, null);
    }

    @Autowired
    public AssessmentService(AnswerRepository answerRepository,
                             ContentService contentService,
                             ProfileService profileService,
                             AuthService authService,
                             PlatformTransactionManager transactionManager) {
        this.answerRepository = answerRepository;
        this.contentService = contentService;
        this.profileService = profileService;
        this.authService = authService;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------
    // Low-level answer helpers
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Optional<String> getText(Long ownerId, String questionId) {
        if (ownerId == null) {
            return Optional.empty();
        }
        return answerRepository.findByOwnerIdAndQuestionId(ownerId, questionId)
                .map(Answer::getText)
                .filter(text -> text != null && !text.isBlank());
    }

    @Transactional(readOnly = true)
    public Optional<Integer> getRating(Long ownerId, String questionId) {
        if (ownerId == null) {
            return Optional.empty();
        }
        return answerRepository.findByOwnerIdAndQuestionId(ownerId, questionId)
                .map(Answer::getRating);
    }

    private void runWrite(Long ownerId, Runnable action) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Owner account is required.");
        }
        synchronized (lockFor(ownerId)) {
            if (transactionTemplate == null) {
                action.run();
                return;
            }
            transactionTemplate.executeWithoutResult(status -> action.run());
        }
    }

    private void saveText(User owner, String questionId, String value) {
        Answer answer = answerRepository.findByOwnerIdAndQuestionId(owner.getId(), questionId)
                .orElseGet(() -> new Answer(owner, questionId));
        answer.setText(value == null ? null : value.trim());
        answerRepository.save(answer);
        answerRepository.flush();
    }

    private void saveRating(User owner, String questionId, Integer rating) {
        if (rating == null || rating < 1 || rating > 5) {
            return;
        }
        Answer answer = answerRepository.findByOwnerIdAndQuestionId(owner.getId(), questionId)
                .orElseGet(() -> new Answer(owner, questionId));
        answer.setRating(rating);
        answerRepository.save(answer);
        answerRepository.flush();
    }

    public static String q1OptionKey(String branchCode) {
        return "tree.branch." + branchCode + ".q1.option";
    }

    public static String q1FollowupKey(String branchCode) {
        return "tree.branch." + branchCode + ".q1.followup";
    }

    public static String q2OptionKey(String branchCode) {
        return "tree.branch." + branchCode + ".q2.option";
    }

    public static String q2FollowupKey(String branchCode) {
        return "tree.branch." + branchCode + ".q2.followup";
    }

    // ------------------------------------------------------------------
    // Root problem tree
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ProblemForm loadProblemForm(Long ownerId) {
        ProblemForm form = new ProblemForm();
        getText(ownerId, Q_ROOT_PROBLEM).ifPresent(form::setRootProblem);
        getText(ownerId, Q_BRANCH).ifPresent(branch -> {
            if (BRANCH_NONE.equals(branch)) {
                form.setBranch(BRANCH_UNSURE);
            } else {
                form.setBranch(branch);
            }
        });
        return form;
    }

    public void saveProblem(Long ownerId, ProblemForm form) {
        if (form == null || form.getBranch() == null) {
            throw new IllegalArgumentException("Problem branch is required.");
        }
        String chosen = form.getBranch().trim().toUpperCase();
        boolean valid = BRANCH_UNSURE.equals(chosen) || contentService.findBranch(chosen).isPresent();
        if (!valid) {
            throw new IllegalArgumentException("Unknown problem branch: " + chosen);
        }

        runWrite(ownerId, () -> {
            User owner = authService.requireUser(ownerId);
            saveText(owner, Q_ROOT_PROBLEM, form.getRootProblem());
            saveText(owner, Q_BRANCH, chosen);
            saveText(owner, Q_NEEDS_DISCUSSION, "false");
        });
    }

    // ------------------------------------------------------------------
    // "I am not sure" diagnostic screen
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public UnsureForm loadUnsureForm(Long ownerId) {
        UnsureForm form = new UnsureForm();
        getText(ownerId, Q_UNSURE_STOPPED).ifPresent(form::setStopped);
        getText(ownerId, Q_UNSURE_WHERE).ifPresent(form::setWhereKept);
        getText(ownerId, Q_UNSURE_WHO).ifPresent(form::setWhoChanges);
        getText(ownerId, Q_BRANCH).ifPresent(branch -> {
            if (contentService.findBranch(branch).isPresent() || BRANCH_NONE.equals(branch)) {
                form.setBranch(branch);
            }
        });
        return form;
    }

    public void saveUnsure(Long ownerId, UnsureForm form) {
        if (form == null || form.getBranch() == null) {
            throw new IllegalArgumentException("Problem branch selection is required.");
        }
        String chosen = form.getBranch().trim().toUpperCase();
        boolean valid = BRANCH_NONE.equals(chosen)
                || BRANCH_UNSURE.equals(chosen)
                || contentService.findBranch(chosen).isPresent();
        if (!valid) {
            throw new IllegalArgumentException("Unknown problem branch: " + chosen);
        }

        runWrite(ownerId, () -> {
            User owner = authService.requireUser(ownerId);
            saveText(owner, Q_UNSURE_STOPPED, form.getStopped());
            saveText(owner, Q_UNSURE_WHERE, form.getWhereKept());
            saveText(owner, Q_UNSURE_WHO, form.getWhoChanges());

            if (BRANCH_NONE.equals(chosen) || BRANCH_UNSURE.equals(chosen)) {
                saveText(owner, Q_BRANCH, BRANCH_NONE);
                saveText(owner, Q_NEEDS_DISCUSSION, "true");
            } else {
                saveText(owner, Q_BRANCH, chosen);
                saveText(owner, Q_NEEDS_DISCUSSION, "false");
            }
        });
    }

    @Transactional(readOnly = true)
    public String getSelectedBranchCode(Long ownerId) {
        return getText(ownerId, Q_BRANCH).orElse("");
    }

    @Transactional(readOnly = true)
    public boolean isNeedsDiscussion(Long ownerId) {
        return "true".equalsIgnoreCase(getText(ownerId, Q_NEEDS_DISCUSSION).orElse("false"));
    }

    // ------------------------------------------------------------------
    // Branch follow-up (2-stage zero-JS flow)
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public FollowupOptionsForm loadFollowupOptionsForm(Long ownerId, String branchCode) {
        FollowupOptionsForm form = new FollowupOptionsForm();
        getText(ownerId, q1OptionKey(branchCode)).ifPresent(form::setQ1Option);
        getText(ownerId, q2OptionKey(branchCode)).ifPresent(form::setQ2Option);
        return form;
    }

    /**
     * Persists selected Q1/Q2 options and clears the corresponding follow-up text
     * if an option changed, preventing stale answers from matching a different prompt.
     */
    public void saveFollowupOptions(Long ownerId, String branchCode, FollowupOptionsForm form) {
        EducationContent.Branch branch = contentService.findBranch(branchCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown branch: " + branchCode));

        if (contentService.findOption(branch.getQ1(), form.getQ1Option()).isEmpty()) {
            throw new IllegalArgumentException("Invalid option for question 1.");
        }
        if (contentService.findOption(branch.getQ2(), form.getQ2Option()).isEmpty()) {
            throw new IllegalArgumentException("Invalid option for question 2.");
        }

        runWrite(ownerId, () -> {
            User owner = authService.requireUser(ownerId);
            String previousQ1 = getText(ownerId, q1OptionKey(branchCode)).orElse(null);
            String previousQ2 = getText(ownerId, q2OptionKey(branchCode)).orElse(null);

            saveText(owner, q1OptionKey(branchCode), form.getQ1Option());
            saveText(owner, q2OptionKey(branchCode), form.getQ2Option());

            if (previousQ1 != null && !previousQ1.equals(form.getQ1Option())) {
                saveText(owner, q1FollowupKey(branchCode), null);
            }
            if (previousQ2 != null && !previousQ2.equals(form.getQ2Option())) {
                saveText(owner, q2FollowupKey(branchCode), null);
            }
        });
    }

    @Transactional(readOnly = true)
    public FollowupAnswersForm loadFollowupAnswersForm(Long ownerId, String branchCode) {
        FollowupAnswersForm form = new FollowupAnswersForm();
        if (contentService.findBranch(branchCode).isPresent()) {
            getText(ownerId, q1FollowupKey(branchCode)).ifPresent(form::setQ1Followup);
            getText(ownerId, q2FollowupKey(branchCode)).ifPresent(form::setQ2Followup);
        }
        getText(ownerId, Q_TRIED_BEFORE).ifPresent(form::setTriedBefore);
        getText(ownerId, Q_GOAL_3MONTHS).ifPresent(form::setGoal3Months);
        return form;
    }

    public void saveFollowupAnswers(Long ownerId, String branchCode, FollowupAnswersForm form) {
        runWrite(ownerId, () -> {
            User owner = authService.requireUser(ownerId);
            if (contentService.findBranch(branchCode).isPresent()) {
                saveText(owner, q1FollowupKey(branchCode), form.getQ1Followup());
                saveText(owner, q2FollowupKey(branchCode), form.getQ2Followup());
            }
            saveText(owner, Q_TRIED_BEFORE, form.getTriedBefore());
            saveText(owner, Q_GOAL_3MONTHS, form.getGoal3Months());
        });
    }

    // ------------------------------------------------------------------
    // Rating steps (1..5)
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public RatingStepForm loadRatingStepForm(Long ownerId, int stepNumber) {
        EducationContent.RatingStep step = contentService.findRatingStep(stepNumber)
                .orElseThrow(() -> new IllegalArgumentException("Invalid step number: " + stepNumber));
        RatingStepForm form = new RatingStepForm();
        List<EducationContent.RatingQuestion> questions = step.getQuestions();
        for (int i = 0; i < questions.size() && i < 3; i++) {
            Integer saved = getRating(ownerId, questions.get(i).getId()).orElse(null);
            form.setValueAt(i, saved);
        }
        return form;
    }

    public void saveRatingStep(Long ownerId, int stepNumber, RatingStepForm form) {
        EducationContent.RatingStep step = contentService.findRatingStep(stepNumber)
                .orElseThrow(() -> new IllegalArgumentException("Invalid step number: " + stepNumber));
        List<EducationContent.RatingQuestion> questions = step.getQuestions();
        runWrite(ownerId, () -> {
            User owner = authService.requireUser(ownerId);
            for (int i = 0; i < questions.size() && i < 3; i++) {
                saveRating(owner, questions.get(i).getId(), form.getValueAt(i));
            }
        });
    }

    // ------------------------------------------------------------------
    // Completion checks & visual stepper builder
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public boolean isProfileComplete(Long ownerId) {
        return profileService.findProfile(ownerId).isPresent();
    }

    @Transactional(readOnly = true)
    public boolean isRootProblemComplete(Long ownerId) {
        String branch = getSelectedBranchCode(ownerId);
        return getText(ownerId, Q_ROOT_PROBLEM).isPresent() && !branch.isEmpty();
    }

    @Transactional(readOnly = true)
    public boolean isFollowupComplete(Long ownerId) {
        String branch = getSelectedBranchCode(ownerId);
        boolean endingsDone = getText(ownerId, Q_TRIED_BEFORE).isPresent() && getText(ownerId, Q_GOAL_3MONTHS).isPresent();
        if (BRANCH_NONE.equals(branch) && isNeedsDiscussion(ownerId)) {
            return endingsDone;
        }
        if (contentService.findBranch(branch).isPresent()) {
            return getText(ownerId, q1OptionKey(branch)).isPresent()
                    && getText(ownerId, q2OptionKey(branch)).isPresent()
                    && getText(ownerId, q1FollowupKey(branch)).isPresent()
                    && getText(ownerId, q2FollowupKey(branch)).isPresent()
                    && endingsDone;
        }
        return false;
    }

    @Transactional(readOnly = true)
    public boolean isRatingStepComplete(Long ownerId, int stepNumber) {
        Optional<EducationContent.RatingStep> stepOpt = contentService.findRatingStep(stepNumber);
        if (stepOpt.isEmpty()) {
            return false;
        }
        return stepOpt.get().getQuestions().stream()
                .allMatch(q -> getRating(ownerId, q.getId()).isPresent());
    }

    @Transactional(readOnly = true)
    public boolean areAllRatingsComplete(Long ownerId) {
        for (int i = 1; i <= contentService.getTotalRatingSteps(); i++) {
            if (!isRatingStepComplete(ownerId, i)) {
                return false;
            }
        }
        return true;
    }

    @Transactional(readOnly = true)
    public boolean isAssessmentComplete(Long ownerId) {
        return isRootProblemComplete(ownerId) && isFollowupComplete(ownerId) && areAllRatingsComplete(ownerId);
    }

    @Transactional(readOnly = true)
    public Optional<String> findFirstIncompleteAssessmentStep(Long ownerId) {
        if (!isRootProblemComplete(ownerId)) {
            return Optional.of("/assessment/problem");
        }
        if (!isFollowupComplete(ownerId)) {
            String branch = getSelectedBranchCode(ownerId);
            if (BRANCH_UNSURE.equals(branch)) {
                return Optional.of("/assessment/problem/not-sure");
            }
            return Optional.of("/assessment/problem/followup");
        }
        for (int step = 1; step <= contentService.getTotalRatingSteps(); step++) {
            if (!isRatingStepComplete(ownerId, step)) {
                return Optional.of("/assessment/step/" + step);
            }
        }
        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public StepperModel buildStepper(Long ownerId, String activeKey) {
        String branch = getSelectedBranchCode(ownerId);
        String followupHref = BRANCH_UNSURE.equals(branch)
                ? "/assessment/problem/not-sure"
                : "/assessment/problem/followup";

        List<StepperModel.StepItem> items = new ArrayList<>();
        items.add(new StepperModel.StepItem("profile", 1, "Profile", "/profile",
                "profile".equals(activeKey), isProfileComplete(ownerId)));
        items.add(new StepperModel.StepItem("problem", 2, "Problem", "/assessment/problem",
                "problem".equals(activeKey), isRootProblemComplete(ownerId)));
        items.add(new StepperModel.StepItem("followup", 3, "Follow-up", followupHref,
                "followup".equals(activeKey), isFollowupComplete(ownerId)));

        for (EducationContent.RatingStep step : contentService.getContent().getRatingSteps()) {
            String key = "step-" + step.getStep();
            String shortLabel = "skills".equals(step.getArea()) ? "Skills" : step.getTitle();
            items.add(new StepperModel.StepItem(
                    key,
                    step.getStep() + 3,
                    shortLabel,
                    "/assessment/step/" + step.getStep(),
                    key.equals(activeKey),
                    isRatingStepComplete(ownerId, step.getStep())
            ));
        }

        int completedCount = 0;
        int currentNumber = 1;
        String currentLabel = "Profile";
        for (StepperModel.StepItem item : items) {
            if (item.isCompleted()) {
                completedCount++;
            }
            if (item.isActive()) {
                currentNumber = item.getNumber();
                currentLabel = item.getLabel();
            }
        }

        return new StepperModel(items, currentNumber, items.size(), completedCount, currentLabel);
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
