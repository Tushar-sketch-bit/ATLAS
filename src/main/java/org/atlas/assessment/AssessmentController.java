package org.atlas.assessment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.atlas.auth.CurrentUserService;
import org.atlas.common.ReadRetryHelper;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/assessment")
@Tag(name = "Assessment", description = "Problem tree, follow-up questions, and 5 rating pages scoped to the signed-in account")
public class AssessmentController {

    private final AssessmentService assessmentService;
    private final ContentService contentService;
    private final CurrentUserService currentUserService;
    private final ReadRetryHelper readRetryHelper;

    public AssessmentController(AssessmentService assessmentService,
                                ContentService contentService,
                                CurrentUserService currentUserService,
                                ReadRetryHelper readRetryHelper) {
        this.assessmentService = assessmentService;
        this.contentService = contentService;
        this.currentUserService = currentUserService;
        this.readRetryHelper = readRetryHelper;
    }

    // ------------------------------------------------------------------
    // 1. Problem tree root page
    // ------------------------------------------------------------------

    @Operation(summary = "Show problem tree root page", description = "Displays the root problem textarea and branch choices (A-D or I am not sure).")
    @ApiResponse(responseCode = "200", description = "Problem tree HTML form")
    @GetMapping("/problem")
    public String showProblem(Model model) {
        Long ownerId = currentUserService.requireCurrentUserId();
        model.addAttribute("problemForm",
                readRetryHelper.execute("assessment.loadProblemForm", () -> assessmentService.loadProblemForm(ownerId)));
        populateProblemModel(ownerId, model);
        return "assessment/problem";
    }

    @Operation(summary = "Save root problem and branch", description = "Redirects to /assessment/problem/not-sure when UNSURE is picked, otherwise /assessment/problem/followup.")
    @ApiResponse(responseCode = "302", description = "Redirect to next screen")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @PostMapping("/problem")
    public String saveProblem(@Valid @ModelAttribute("problemForm") ProblemForm form,
                              BindingResult bindingResult,
                              Model model,
                              HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        String chosen = form.getBranch() == null ? "" : form.getBranch().trim().toUpperCase();
        boolean validBranch = AssessmentService.BRANCH_UNSURE.equals(chosen)
                || contentService.findBranch(chosen).isPresent();

        if (!validBranch && !chosen.isEmpty()) {
            bindingResult.rejectValue("branch", "branch.invalid", "Please choose one of the listed branches.");
        }

        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            populateProblemModel(ownerId, model);
            return "assessment/problem";
        }

        assessmentService.saveProblem(ownerId, form);
        if (AssessmentService.BRANCH_UNSURE.equals(chosen)) {
            return "redirect:/assessment/problem/not-sure";
        }
        return "redirect:/assessment/problem/followup";
    }

    private void populateProblemModel(Long ownerId, Model model) {
        model.addAttribute("content", contentService.getContent());
        model.addAttribute("stepper",
                readRetryHelper.execute("assessment.buildStepper", () -> assessmentService.buildStepper(ownerId, "problem")));
    }

    // ------------------------------------------------------------------
    // 2. "I am not sure" screen
    // ------------------------------------------------------------------

    @Operation(summary = "Show 'I am not sure' diagnostic prompts", description = "Asks 3 context prompts and asks the user to pick a branch or continue without one.")
    @ApiResponse(responseCode = "200", description = "Diagnostic prompts HTML form")
    @GetMapping("/problem/not-sure")
    public String showNotSure(Model model) {
        Long ownerId = currentUserService.requireCurrentUserId();
        model.addAttribute("unsureForm",
                readRetryHelper.execute("assessment.loadUnsureForm", () -> assessmentService.loadUnsureForm(ownerId)));
        populateUnsureModel(ownerId, model);
        return "assessment/problem-unsure";
    }

    @Operation(summary = "Save diagnostic prompts", description = "Sets needsDiscussion=true when continuing with branch=NONE, then redirects to /assessment/problem/followup.")
    @ApiResponse(responseCode = "302", description = "Redirect to follow-up or wrap-up screen")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @PostMapping("/problem/not-sure")
    public String saveNotSure(@Valid @ModelAttribute("unsureForm") UnsureForm form,
                              BindingResult bindingResult,
                              Model model,
                              HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        String chosen = form.getBranch() == null ? "" : form.getBranch().trim().toUpperCase();
        boolean validChoice = AssessmentService.BRANCH_NONE.equals(chosen)
                || AssessmentService.BRANCH_UNSURE.equals(chosen)
                || contentService.findBranch(chosen).isPresent();

        if (!validChoice && !chosen.isEmpty()) {
            bindingResult.rejectValue("branch", "branch.invalid", "Please choose one of the listed options.");
        }

        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            populateUnsureModel(ownerId, model);
            return "assessment/problem-unsure";
        }

        assessmentService.saveUnsure(ownerId, form);
        return "redirect:/assessment/problem/followup";
    }

    private void populateUnsureModel(Long ownerId, Model model) {
        model.addAttribute("content", contentService.getContent());
        model.addAttribute("stepper",
                readRetryHelper.execute("assessment.buildStepper", () -> assessmentService.buildStepper(ownerId, "followup")));
    }

    // ------------------------------------------------------------------
    // 3. Separate follow-up screen (2-stage PRG for zero-JS branching)
    // ------------------------------------------------------------------

    @Operation(summary = "Show follow-up or wrap-up screen", description = "Shows Q1/Q2 options (edit=options), matching follow-ups, or wrap-up prompts when needsDiscussion is active.")
    @ApiResponse(responseCode = "200", description = "Follow-up HTML screen")
    @GetMapping("/problem/followup")
    public String showFollowup(@Parameter(description = "Pass 'options' to re-select branch Q1/Q2 options")
                               @RequestParam(name = "edit", required = false) String edit, Model model) {
        Long ownerId = currentUserService.requireCurrentUserId();
        String branchCode = readRetryHelper.execute("assessment.getSelectedBranchCode",
                () -> assessmentService.getSelectedBranchCode(ownerId));
        if (branchCode.isEmpty()) {
            return "redirect:/assessment/problem";
        }
        if (AssessmentService.BRANCH_UNSURE.equals(branchCode)) {
            return "redirect:/assessment/problem/not-sure";
        }

        if (AssessmentService.BRANCH_NONE.equals(branchCode)) {
            model.addAttribute("needsDiscussion", true);
            model.addAttribute("stage", "wrapup");
            model.addAttribute("answersForm",
                    readRetryHelper.execute("assessment.loadFollowupAnswers",
                            () -> assessmentService.loadFollowupAnswersForm(ownerId, branchCode)));
            populateFollowupBase(ownerId, model);
            return "assessment/problem-followup";
        }

        EducationContent.Branch branch = contentService.findBranch(branchCode).orElse(null);
        if (branch == null) {
            return "redirect:/assessment/problem";
        }

        FollowupOptionsForm optionsForm = readRetryHelper.execute("assessment.loadFollowupOptions",
                () -> assessmentService.loadFollowupOptionsForm(ownerId, branchCode));
        boolean hasBothOptions = optionsForm.getQ1Option() != null && optionsForm.getQ2Option() != null;
        boolean forceOptions = "options".equals(edit) || !hasBothOptions;

        model.addAttribute("needsDiscussion", false);
        model.addAttribute("branch", branch);
        model.addAttribute("optionsForm", optionsForm);
        populateFollowupBase(ownerId, model);

        if (forceOptions) {
            model.addAttribute("stage", "options");
        } else {
            EducationContent.BranchOption q1Selected =
                    contentService.findOption(branch.getQ1(), optionsForm.getQ1Option()).orElse(null);
            EducationContent.BranchOption q2Selected =
                    contentService.findOption(branch.getQ2(), optionsForm.getQ2Option()).orElse(null);
            if (q1Selected == null || q2Selected == null) {
                model.addAttribute("stage", "options");
            } else {
                model.addAttribute("stage", "answers");
                model.addAttribute("q1Selected", q1Selected);
                model.addAttribute("q2Selected", q2Selected);
                model.addAttribute("answersForm",
                        readRetryHelper.execute("assessment.loadFollowupAnswers",
                                () -> assessmentService.loadFollowupAnswersForm(ownerId, branchCode)));
            }
        }
        return "assessment/problem-followup";
    }

    @Operation(summary = "Save branch Q1 and Q2 option selections", description = "Stage 1 of zero-JS follow-up flow; redirects back to /assessment/problem/followup to reveal matching follow-up prompts.")
    @ApiResponse(responseCode = "302", description = "Redirect to follow-up answers stage")
    @ApiResponse(responseCode = "400", description = "Invalid option selection")
    @PostMapping("/problem/followup/options")
    public String saveFollowupOptions(@Valid @ModelAttribute("optionsForm") FollowupOptionsForm form,
                                      BindingResult bindingResult,
                                      Model model,
                                      HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        String branchCode = readRetryHelper.execute("assessment.getSelectedBranchCode",
                () -> assessmentService.getSelectedBranchCode(ownerId));
        EducationContent.Branch branch = contentService.findBranch(branchCode).orElse(null);
        if (branch == null) {
            return "redirect:/assessment/problem";
        }

        if (form.getQ1Option() != null && !form.getQ1Option().isBlank()
                && contentService.findOption(branch.getQ1(), form.getQ1Option()).isEmpty()) {
            bindingResult.rejectValue("q1Option", "option.invalid", "Please choose one of the listed options.");
        }
        if (form.getQ2Option() != null && !form.getQ2Option().isBlank()
                && contentService.findOption(branch.getQ2(), form.getQ2Option()).isEmpty()) {
            bindingResult.rejectValue("q2Option", "option.invalid", "Please choose one of the listed options.");
        }

        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("needsDiscussion", false);
            model.addAttribute("branch", branch);
            model.addAttribute("stage", "options");
            populateFollowupBase(ownerId, model);
            return "assessment/problem-followup";
        }

        assessmentService.saveFollowupOptions(ownerId, branchCode, form);
        return "redirect:/assessment/problem/followup";
    }

    @Operation(summary = "Save follow-up answers and ending goals", description = "Saves follow-up text, triedBefore, and goal3Months, then redirects to /assessment/step/1.")
    @ApiResponse(responseCode = "302", description = "Redirect to rating step 1 or option selection if options are missing")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @PostMapping("/problem/followup")
    public String saveFollowupAnswers(@Valid @ModelAttribute("answersForm") FollowupAnswersForm form,
                                      BindingResult bindingResult,
                                      Model model,
                                      HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        String branchCode = readRetryHelper.execute("assessment.getSelectedBranchCode",
                () -> assessmentService.getSelectedBranchCode(ownerId));
        if (branchCode.isEmpty() || AssessmentService.BRANCH_UNSURE.equals(branchCode)) {
            return "redirect:/assessment/problem";
        }

        boolean needsDiscussion = AssessmentService.BRANCH_NONE.equals(branchCode);
        EducationContent.Branch branch = needsDiscussion ? null : contentService.findBranch(branchCode).orElse(null);
        if (!needsDiscussion && branch == null) {
            return "redirect:/assessment/problem";
        }

        FollowupOptionsForm optionsForm = null;
        EducationContent.BranchOption q1Selected = null;
        EducationContent.BranchOption q2Selected = null;
        if (!needsDiscussion) {
            optionsForm = readRetryHelper.execute("assessment.loadFollowupOptions",
                    () -> assessmentService.loadFollowupOptionsForm(ownerId, branchCode));
            q1Selected = contentService.findOption(branch.getQ1(), optionsForm.getQ1Option()).orElse(null);
            q2Selected = contentService.findOption(branch.getQ2(), optionsForm.getQ2Option()).orElse(null);
            if (q1Selected == null || q2Selected == null) {
                return "redirect:/assessment/problem/followup?edit=options";
            }
            if (isBlank(form.getQ1Followup())) {
                bindingResult.rejectValue("q1Followup", "required", "Please answer the follow-up question.");
            }
            if (isBlank(form.getQ2Followup())) {
                bindingResult.rejectValue("q2Followup", "required", "Please answer the follow-up question.");
            }
        }

        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("needsDiscussion", needsDiscussion);
            populateFollowupBase(ownerId, model);
            if (needsDiscussion) {
                model.addAttribute("stage", "wrapup");
            } else {
                model.addAttribute("stage", "answers");
                model.addAttribute("branch", branch);
                model.addAttribute("optionsForm", optionsForm);
                model.addAttribute("q1Selected", q1Selected);
                model.addAttribute("q2Selected", q2Selected);
            }
            return "assessment/problem-followup";
        }

        assessmentService.saveFollowupAnswers(ownerId, branchCode, form);
        return "redirect:/assessment/step/1";
    }

    private void populateFollowupBase(Long ownerId, Model model) {
        model.addAttribute("content", contentService.getContent());
        model.addAttribute("stepper",
                readRetryHelper.execute("assessment.buildStepper", () -> assessmentService.buildStepper(ownerId, "followup")));
    }

    // ------------------------------------------------------------------
    // 4. Five rating pages (/assessment/step/1..5)
    // ------------------------------------------------------------------

    @Operation(summary = "Show rating page (1..5)", description = "Renders 3 statements for Tools (1), Workflows (2), Data (3), Team skills (4), or Challenges (5).")
    @ApiResponse(responseCode = "200", description = "Rating step HTML form")
    @GetMapping("/step/{step}")
    public String showRatingStep(@Parameter(description = "Rating page number from 1 to 5")
                                 @PathVariable("step") int step, Model model) {
        Long ownerId = currentUserService.requireCurrentUserId();
        EducationContent.RatingStep ratingStep = contentService.findRatingStep(step).orElse(null);
        if (ratingStep == null) {
            return "redirect:/assessment/step/1";
        }
        model.addAttribute("ratingForm",
                readRetryHelper.execute("assessment.loadRatingStep", () -> assessmentService.loadRatingStepForm(ownerId, step)));
        populateRatingModel(ownerId, model, ratingStep);
        return "assessment/rating-step";
    }

    @Operation(summary = "Save partial ratings and go back", description = "Saves any valid 1-5 ratings provided without failing on blank items, then redirects to the previous page.")
    @ApiResponse(responseCode = "302", description = "Redirect to previous step or follow-up screen")
    @ApiResponse(responseCode = "400", description = "Invalid non-numeric or out-of-range rating value")
    @PostMapping(value = "/step/{step}", params = "direction=back")
    public String saveAndGoBack(@Parameter(description = "Rating page number from 1 to 5")
                                @PathVariable("step") int step,
                                @ModelAttribute("ratingForm") RatingStepForm form,
                                BindingResult bindingResult,
                                Model model,
                                HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        EducationContent.RatingStep ratingStep = contentService.findRatingStep(step).orElse(null);
        if (ratingStep == null) {
            return "redirect:/assessment/step/1";
        }
        if (bindingResult.hasErrors() || hasOutOfRangeRating(form)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            populateRatingModel(ownerId, model, ratingStep);
            model.addAttribute("errorMessage", "Ratings must be whole numbers between 1 and 5.");
            return "assessment/rating-step";
        }
        assessmentService.saveRatingStep(ownerId, step, form);
        if (step <= 1) {
            return "redirect:/assessment/problem/followup";
        }
        return "redirect:/assessment/step/" + (step - 1);
    }

    @Operation(summary = "Validate, save ratings, and advance (or go back)", description = "Requires all 3 ratings (1-5) for direction=next and redirects to the next step or /results once all steps are complete.")
    @ApiResponse(responseCode = "302", description = "Redirect to next rating step, /results, or step 5 completion note if earlier steps remain")
    @ApiResponse(responseCode = "400", description = "Rating step HTML form with validation errors")
    @PostMapping("/step/{step}")
    public String saveAndGoNext(@Parameter(description = "Rating page number from 1 to 5")
                                @PathVariable("step") int step,
                                @Valid @ModelAttribute("ratingForm") RatingStepForm form,
                                BindingResult bindingResult,
                                Model model,
                                HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        EducationContent.RatingStep ratingStep = contentService.findRatingStep(step).orElse(null);
        if (ratingStep == null) {
            return "redirect:/assessment/step/1";
        }

        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            populateRatingModel(ownerId, model, ratingStep);
            return "assessment/rating-step";
        }

        assessmentService.saveRatingStep(ownerId, step, form);

        if (step < contentService.getTotalRatingSteps()) {
            return "redirect:/assessment/step/" + (step + 1);
        }
        if (readRetryHelper.execute("assessment.isAssessmentComplete", () -> assessmentService.isAssessmentComplete(ownerId))) {
            return "redirect:/results";
        }
        return "redirect:/assessment/step/" + step + "?done";
    }

    private void populateRatingModel(Long ownerId, Model model, EducationContent.RatingStep ratingStep) {
        model.addAttribute("ratingStep", ratingStep);
        model.addAttribute("scale", contentService.getContent().getScale());
        model.addAttribute("totalSteps", contentService.getTotalRatingSteps());
        model.addAttribute("stepper",
                readRetryHelper.execute("assessment.buildStepper",
                        () -> assessmentService.buildStepper(ownerId, "step-" + ratingStep.getStep())));
        boolean complete = readRetryHelper.execute("assessment.isAssessmentComplete",
                () -> assessmentService.isAssessmentComplete(ownerId));
        model.addAttribute("assessmentComplete", complete);
        model.addAttribute("firstIncompleteStep",
                complete ? "/results"
                        : readRetryHelper.execute("assessment.findFirstIncomplete",
                                () -> assessmentService.findFirstIncompleteAssessmentStep(ownerId).orElse("/assessment/problem")));
    }

    private boolean hasOutOfRangeRating(RatingStepForm form) {
        for (int i = 0; i < 3; i++) {
            Integer val = form.getValueAt(i);
            if (val != null && (val < 1 || val > 5)) {
                return true;
            }
        }
        return false;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
