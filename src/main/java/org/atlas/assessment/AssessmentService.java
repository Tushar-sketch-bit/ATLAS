package org.atlas.assessment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.atlas.profile.ProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages problem-tree answers, 1-5 rating steps, and stepper progress.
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

    private final AnswerRepository answerRepository;
    private final ContentService contentService;
    private final ProfileService profileService;

    public AssessmentService(AnswerRepository answerRepository,
                             ContentService contentService,
                             ProfileService profileService) {
        this.answerRepository = answerRepository;
        this.contentService = contentService;
        this.profileService = profileService;
    }

    // ------------------------------------------------------------------
    // Low-level answer helpers
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Optional<String> getText(String questionId) {
        return answerRepository.findByQuestionId(questionId)
                .map(Answer::getText)
                .filter(text -> text != null && !text.isBlank());
    }

    @Transactional(readOnly = true)
    public Optional<Integer> getRating(String questionId) {
        return answerRepository.findByQuestionId(questionId)
                .map(Answer::getRating);
    }

    private void saveText(String questionId, String value) {
        Answer answer = answerRepository.findByQuestionId(questionId)
                .orElseGet(() -> new Answer(questionId));
        answer.setText(value == null ? null : value.trim());
        answerRepository.save(answer);
    }

    private void saveRating(String questionId, Integer rating) {
        if (rating == null || rating < 1 || rating > 5) {
            return;
        }
        Answer answer = answerRepository.findByQuestionId(questionId)
                .orElseGet(() -> new Answer(questionId));
        answer.setRating(rating);
        answerRepository.save(answer);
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
    public ProblemForm loadProblemForm() {
        ProblemForm form = new ProblemForm();
        getText(Q_ROOT_PROBLEM).ifPresent(form::setRootProblem);
        getText(Q_BRANCH).ifPresent(branch -> {
            if (BRANCH_NONE.equals(branch)) {
                form.setBranch(BRANCH_UNSURE);
            } else {
                form.setBranch(branch);
            }
        });
        return form;
    }

    @Transactional
    public void saveProblem(ProblemForm form) {
        saveText(Q_ROOT_PROBLEM, form.getRootProblem());
        String chosen = form.getBranch().trim().toUpperCase();
        if (BRANCH_UNSURE.equals(chosen)) {
            saveText(Q_BRANCH, BRANCH_UNSURE);
            saveText(Q_NEEDS_DISCUSSION, "false");
        } else if (contentService.findBranch(chosen).isPresent()) {
            saveText(Q_BRANCH, chosen);
            saveText(Q_NEEDS_DISCUSSION, "false");
        } else {
            throw new IllegalArgumentException("Unknown problem branch: " + chosen);
        }
    }

    // ------------------------------------------------------------------
    // "I am not sure" diagnostic screen
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public UnsureForm loadUnsureForm() {
        UnsureForm form = new UnsureForm();
        getText(Q_UNSURE_STOPPED).ifPresent(form::setStopped);
        getText(Q_UNSURE_WHERE).ifPresent(form::setWhereKept);
        getText(Q_UNSURE_WHO).ifPresent(form::setWhoChanges);
        getText(Q_BRANCH).ifPresent(branch -> {
            if (contentService.findBranch(branch).isPresent() || BRANCH_NONE.equals(branch)) {
                form.setBranch(branch);
            }
        });
        return form;
    }

    @Transactional
    public void saveUnsure(UnsureForm form) {
        saveText(Q_UNSURE_STOPPED, form.getStopped());
        saveText(Q_UNSURE_WHERE, form.getWhereKept());
        saveText(Q_UNSURE_WHO, form.getWhoChanges());

        String chosen = form.getBranch().trim().toUpperCase();
        if (BRANCH_NONE.equals(chosen) || BRANCH_UNSURE.equals(chosen)) {
            saveText(Q_BRANCH, BRANCH_NONE);
            saveText(Q_NEEDS_DISCUSSION, "true");
        } else if (contentService.findBranch(chosen).isPresent()) {
            saveText(Q_BRANCH, chosen);
            saveText(Q_NEEDS_DISCUSSION, "false");
        } else {
            throw new IllegalArgumentException("Unknown problem branch: " + chosen);
        }
    }

    @Transactional(readOnly = true)
    public String getSelectedBranchCode() {
        return getText(Q_BRANCH).orElse("");
    }

    @Transactional(readOnly = true)
    public boolean isNeedsDiscussion() {
        return "true".equalsIgnoreCase(getText(Q_NEEDS_DISCUSSION).orElse("false"));
    }

    // ------------------------------------------------------------------
    // Branch follow-up (2-stage zero-JS flow)
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public FollowupOptionsForm loadFollowupOptionsForm(String branchCode) {
        FollowupOptionsForm form = new FollowupOptionsForm();
        getText(q1OptionKey(branchCode)).ifPresent(form::setQ1Option);
        getText(q2OptionKey(branchCode)).ifPresent(form::setQ2Option);
        return form;
    }

    @Transactional
    public void saveFollowupOptions(String branchCode, FollowupOptionsForm form) {
        EducationContent.Branch branch = contentService.findBranch(branchCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown branch: " + branchCode));

        if (contentService.findOption(branch.getQ1(), form.getQ1Option()).isEmpty()) {
            throw new IllegalArgumentException("Invalid option for question 1.");
        }
        if (contentService.findOption(branch.getQ2(), form.getQ2Option()).isEmpty()) {
            throw new IllegalArgumentException("Invalid option for question 2.");
        }

        saveText(q1OptionKey(branchCode), form.getQ1Option());
        saveText(q2OptionKey(branchCode), form.getQ2Option());
    }

    @Transactional(readOnly = true)
    public FollowupAnswersForm loadFollowupAnswersForm(String branchCode) {
        FollowupAnswersForm form = new FollowupAnswersForm();
        if (contentService.findBranch(branchCode).isPresent()) {
            getText(q1FollowupKey(branchCode)).ifPresent(form::setQ1Followup);
            getText(q2FollowupKey(branchCode)).ifPresent(form::setQ2Followup);
        }
        getText(Q_TRIED_BEFORE).ifPresent(form::setTriedBefore);
        getText(Q_GOAL_3MONTHS).ifPresent(form::setGoal3Months);
        return form;
    }

    @Transactional
    public void saveFollowupAnswers(String branchCode, FollowupAnswersForm form) {
        if (contentService.findBranch(branchCode).isPresent()) {
            saveText(q1FollowupKey(branchCode), form.getQ1Followup());
            saveText(q2FollowupKey(branchCode), form.getQ2Followup());
        }
        saveText(Q_TRIED_BEFORE, form.getTriedBefore());
        saveText(Q_GOAL_3MONTHS, form.getGoal3Months());
    }

    // ------------------------------------------------------------------
    // Rating steps (1..5)
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public RatingStepForm loadRatingStepForm(int stepNumber) {
        EducationContent.RatingStep step = contentService.findRatingStep(stepNumber)
                .orElseThrow(() -> new IllegalArgumentException("Invalid step number: " + stepNumber));
        RatingStepForm form = new RatingStepForm();
        List<EducationContent.RatingQuestion> questions = step.getQuestions();
        for (int i = 0; i < questions.size() && i < 3; i++) {
            Integer saved = getRating(questions.get(i).getId()).orElse(null);
            form.setValueAt(i, saved);
        }
        return form;
    }

    @Transactional
    public void saveRatingStep(int stepNumber, RatingStepForm form) {
        EducationContent.RatingStep step = contentService.findRatingStep(stepNumber)
                .orElseThrow(() -> new IllegalArgumentException("Invalid step number: " + stepNumber));
        List<EducationContent.RatingQuestion> questions = step.getQuestions();
        for (int i = 0; i < questions.size() && i < 3; i++) {
            saveRating(questions.get(i).getId(), form.getValueAt(i));
        }
    }

    // ------------------------------------------------------------------
    // Completion checks & visual stepper builder
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public boolean isProfileComplete() {
        return profileService.findProfile().isPresent();
    }

    @Transactional(readOnly = true)
    public boolean isRootProblemComplete() {
        String branch = getSelectedBranchCode();
        return getText(Q_ROOT_PROBLEM).isPresent() && !branch.isEmpty();
    }

    @Transactional(readOnly = true)
    public boolean isFollowupComplete() {
        String branch = getSelectedBranchCode();
        boolean endingsDone = getText(Q_TRIED_BEFORE).isPresent() && getText(Q_GOAL_3MONTHS).isPresent();
        if (BRANCH_NONE.equals(branch) && isNeedsDiscussion()) {
            return endingsDone;
        }
        if (contentService.findBranch(branch).isPresent()) {
            return getText(q1OptionKey(branch)).isPresent()
                    && getText(q2OptionKey(branch)).isPresent()
                    && getText(q1FollowupKey(branch)).isPresent()
                    && getText(q2FollowupKey(branch)).isPresent()
                    && endingsDone;
        }
        return false;
    }

    @Transactional(readOnly = true)
    public boolean isRatingStepComplete(int stepNumber) {
        Optional<EducationContent.RatingStep> stepOpt = contentService.findRatingStep(stepNumber);
        if (stepOpt.isEmpty()) {
            return false;
        }
        return stepOpt.get().getQuestions().stream()
                .allMatch(q -> getRating(q.getId()).isPresent());
    }

    @Transactional(readOnly = true)
    public boolean areAllRatingsComplete() {
        for (int i = 1; i <= contentService.getTotalRatingSteps(); i++) {
            if (!isRatingStepComplete(i)) {
                return false;
            }
        }
        return true;
    }

    @Transactional(readOnly = true)
    public boolean isAssessmentComplete() {
        return isRootProblemComplete() && isFollowupComplete() && areAllRatingsComplete();
    }

    @Transactional(readOnly = true)
    public StepperModel buildStepper(String activeKey) {
        String branch = getSelectedBranchCode();
        String followupHref = BRANCH_UNSURE.equals(branch)
                ? "/assessment/problem/not-sure"
                : "/assessment/problem/followup";

        List<StepperModel.StepItem> items = new ArrayList<>();
        items.add(new StepperModel.StepItem("profile", 1, "Profile", "/profile",
                "profile".equals(activeKey), isProfileComplete()));
        items.add(new StepperModel.StepItem("problem", 2, "Problem", "/assessment/problem",
                "problem".equals(activeKey), isRootProblemComplete()));
        items.add(new StepperModel.StepItem("followup", 3, "Follow-up", followupHref,
                "followup".equals(activeKey), isFollowupComplete()));

        for (EducationContent.RatingStep step : contentService.getContent().getRatingSteps()) {
            String key = "step-" + step.getStep();
            String shortLabel = "skills".equals(step.getArea()) ? "Skills" : step.getTitle();
            items.add(new StepperModel.StepItem(
                    key,
                    step.getStep() + 3,
                    shortLabel,
                    "/assessment/step/" + step.getStep(),
                    key.equals(activeKey),
                    isRatingStepComplete(step.getStep())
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
}
