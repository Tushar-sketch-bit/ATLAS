package org.atlas.assessment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@Tag(name = "Assessment", description = "Problem tree, follow-up questions, and 5 rating pages (requires login)")
public class AssessmentController {

    private final AssessmentService assessmentService;
    private final ContentService contentService;

    public AssessmentController(AssessmentService assessmentService, ContentService contentService) {
        this.assessmentService = assessmentService;
        this.contentService = contentService;
    }

    // ------------------------------------------------------------------
    // 1. Problem tree root page
    // ------------------------------------------------------------------

    @Operation(summary = "Show problem tree root page", description = "Displays the root problem textarea and branch choices (A-D or I am not sure).")
    @ApiResponse(responseCode = "200", description = "Problem tree HTML form")
    @GetMapping("/problem")
    public String showProblem(Model model) {
        model.addAttribute("problemForm", assessmentService.loadProblemForm());
        populateProblemModel(model);
        return "assessment/problem";
    }

    @Operation(summary = "Save root problem and branch", description = "Redirects to /assessment/problem/not-sure when UNSURE is picked, otherwise /assessment/problem/followup.")
    @ApiResponse(responseCode = "302", description = "Redirect to next screen")
    @PostMapping("/problem")
    public String saveProblem(@Valid @ModelAttribute("problemForm") ProblemForm form,
                              BindingResult bindingResult,
                              Model model) {
        String chosen = form.getBranch() == null ? "" : form.getBranch().trim().toUpperCase();
        boolean validBranch = AssessmentService.BRANCH_UNSURE.equals(chosen)
                || contentService.findBranch(chosen).isPresent();

        if (!validBranch && !chosen.isEmpty()) {
            bindingResult.rejectValue("branch", "branch.invalid", "Please choose one of the listed branches.");
        }

        if (bindingResult.hasErrors()) {
            populateProblemModel(model);
            return "assessment/problem";
        }

        assessmentService.saveProblem(form);
        if (AssessmentService.BRANCH_UNSURE.equals(chosen)) {
            return "redirect:/assessment/problem/not-sure";
        }
        return "redirect:/assessment/problem/followup";
    }

    private void populateProblemModel(Model model) {
        model.addAttribute("content", contentService.getContent());
        model.addAttribute("stepper", assessmentService.buildStepper("problem"));
    }

    // ------------------------------------------------------------------
    // 2. "I am not sure" screen
    // ------------------------------------------------------------------

    @Operation(summary = "Show 'I am not sure' diagnostic prompts", description = "Asks 3 context prompts and asks the user to pick a branch or continue without one.")
    @ApiResponse(responseCode = "200", description = "Diagnostic prompts HTML form")
    @GetMapping("/problem/not-sure")
    public String showNotSure(Model model) {
        model.addAttribute("unsureForm", assessmentService.loadUnsureForm());
        populateUnsureModel(model);
        return "assessment/problem-unsure";
    }

    @Operation(summary = "Save diagnostic prompts", description = "Sets needsDiscussion=true when continuing with branch=NONE, then redirects to /assessment/problem/followup.")
    @ApiResponse(responseCode = "302", description = "Redirect to follow-up or wrap-up screen")
    @PostMapping("/problem/not-sure")
    public String saveNotSure(@Valid @ModelAttribute("unsureForm") UnsureForm form,
                              BindingResult bindingResult,
                              Model model) {
        String chosen = form.getBranch() == null ? "" : form.getBranch().trim().toUpperCase();
        boolean validChoice = AssessmentService.BRANCH_NONE.equals(chosen)
                || AssessmentService.BRANCH_UNSURE.equals(chosen)
                || contentService.findBranch(chosen).isPresent();

        if (!validChoice && !chosen.isEmpty()) {
            bindingResult.rejectValue("branch", "branch.invalid", "Please choose one of the listed options.");
        }

        if (bindingResult.hasErrors()) {
            populateUnsureModel(model);
            return "assessment/problem-unsure";
        }

        assessmentService.saveUnsure(form);
        return "redirect:/assessment/problem/followup";
    }

    private void populateUnsureModel(Model model) {
        model.addAttribute("content", contentService.getContent());
        model.addAttribute("stepper", assessmentService.buildStepper("followup"));
    }

    // ------------------------------------------------------------------
    // 3. Separate follow-up screen (2-stage PRG for zero-JS branching)
    // ------------------------------------------------------------------

    @Operation(summary = "Show follow-up or wrap-up screen", description = "Shows Q1/Q2 options (edit=options), matching follow-ups, or wrap-up prompts when needsDiscussion is active.")
    @ApiResponse(responseCode = "200", description = "Follow-up HTML screen")
    @GetMapping("/problem/followup")
    public String showFollowup(@Parameter(description = "Pass 'options' to re-select branch Q1/Q2 options")
                               @RequestParam(name = "edit", required = false) String edit, Model model) {
        String branchCode = assessmentService.getSelectedBranchCode();
        if (branchCode.isEmpty()) {
            return "redirect:/assessment/problem";
        }
        if (AssessmentService.BRANCH_UNSURE.equals(branchCode)) {
            return "redirect:/assessment/problem/not-sure";
        }

        if (AssessmentService.BRANCH_NONE.equals(branchCode)) {
            model.addAttribute("needsDiscussion", true);
            model.addAttribute("stage", "wrapup");
            model.addAttribute("answersForm", assessmentService.loadFollowupAnswersForm(branchCode));
            populateFollowupBase(model);
            return "assessment/problem-followup";
        }

        EducationContent.Branch branch = contentService.findBranch(branchCode).orElse(null);
        if (branch == null) {
            return "redirect:/assessment/problem";
        }

        FollowupOptionsForm optionsForm = assessmentService.loadFollowupOptionsForm(branchCode);
        boolean hasBothOptions = optionsForm.getQ1Option() != null && optionsForm.getQ2Option() != null;
        boolean forceOptions = "options".equals(edit) || !hasBothOptions;

        model.addAttribute("needsDiscussion", false);
        model.addAttribute("branch", branch);
        model.addAttribute("optionsForm", optionsForm);
        populateFollowupBase(model);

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
                model.addAttribute("answersForm", assessmentService.loadFollowupAnswersForm(branchCode));
            }
        }
        return "assessment/problem-followup";
    }

    @Operation(summary = "Save branch Q1 and Q2 option selections", description = "Stage 1 of zero-JS follow-up flow; redirects back to /assessment/problem/followup to reveal matching follow-up prompts.")
    @ApiResponse(responseCode = "302", description = "Redirect to follow-up answers stage")
    @PostMapping("/problem/followup/options")
    public String saveFollowupOptions(@Valid @ModelAttribute("optionsForm") FollowupOptionsForm form,
                                      BindingResult bindingResult,
                                      Model model) {
        String branchCode = assessmentService.getSelectedBranchCode();
        EducationContent.Branch branch = contentService.findBranch(branchCode).orElse(null);
        if (branch == null) {
            return "redirect:/assessment/problem";
        }

        if (bindingResult.hasErrors()) {
            model.addAttribute("needsDiscussion", false);
            model.addAttribute("branch", branch);
            model.addAttribute("stage", "options");
            populateFollowupBase(model);
            return "assessment/problem-followup";
        }

        assessmentService.saveFollowupOptions(branchCode, form);
        return "redirect:/assessment/problem/followup";
    }

    @Operation(summary = "Save follow-up answers and ending goals", description = "Saves follow-up text, triedBefore, and goal3Months, then redirects to /assessment/step/1.")
    @ApiResponse(responseCode = "302", description = "Redirect to rating step 1")
    @PostMapping("/problem/followup")
    public String saveFollowupAnswers(@Valid @ModelAttribute("answersForm") FollowupAnswersForm form,
                                      BindingResult bindingResult,
                                      Model model) {
        String branchCode = assessmentService.getSelectedBranchCode();
        if (branchCode.isEmpty() || AssessmentService.BRANCH_UNSURE.equals(branchCode)) {
            return "redirect:/assessment/problem";
        }

        boolean needsDiscussion = AssessmentService.BRANCH_NONE.equals(branchCode);
        EducationContent.Branch branch = needsDiscussion ? null : contentService.findBranch(branchCode).orElse(null);
        if (!needsDiscussion && branch == null) {
            return "redirect:/assessment/problem";
        }

        if (!needsDiscussion) {
            if (isBlank(form.getQ1Followup())) {
                bindingResult.rejectValue("q1Followup", "required", "Please answer the follow-up question.");
            }
            if (isBlank(form.getQ2Followup())) {
                bindingResult.rejectValue("q2Followup", "required", "Please answer the follow-up question.");
            }
        }

        if (bindingResult.hasErrors()) {
            model.addAttribute("needsDiscussion", needsDiscussion);
            populateFollowupBase(model);
            if (needsDiscussion) {
                model.addAttribute("stage", "wrapup");
            } else {
                FollowupOptionsForm optionsForm = assessmentService.loadFollowupOptionsForm(branchCode);
                model.addAttribute("stage", "answers");
                model.addAttribute("branch", branch);
                model.addAttribute("optionsForm", optionsForm);
                model.addAttribute("q1Selected", contentService.findOption(branch.getQ1(), optionsForm.getQ1Option()).orElse(null));
                model.addAttribute("q2Selected", contentService.findOption(branch.getQ2(), optionsForm.getQ2Option()).orElse(null));
            }
            return "assessment/problem-followup";
        }

        assessmentService.saveFollowupAnswers(branchCode, form);
        return "redirect:/assessment/step/1";
    }

    private void populateFollowupBase(Model model) {
        model.addAttribute("content", contentService.getContent());
        model.addAttribute("stepper", assessmentService.buildStepper("followup"));
    }

    // ------------------------------------------------------------------
    // 4. Five rating pages (/assessment/step/1..5)
    // ------------------------------------------------------------------

    @Operation(summary = "Show rating page (1..5)", description = "Renders 3 statements for Tools (1), Workflows (2), Data (3), Team skills (4), or Challenges (5).")
    @ApiResponse(responseCode = "200", description = "Rating step HTML form")
    @GetMapping("/step/{step}")
    public String showRatingStep(@Parameter(description = "Rating page number from 1 to 5")
                                 @PathVariable("step") int step, Model model) {
        EducationContent.RatingStep ratingStep = contentService.findRatingStep(step).orElse(null);
        if (ratingStep == null) {
            return "redirect:/assessment/step/1";
        }
        model.addAttribute("ratingForm", assessmentService.loadRatingStepForm(step));
        populateRatingModel(model, ratingStep);
        return "assessment/rating-step";
    }

    @Operation(summary = "Save partial ratings and go back", description = "Saves any valid 1-5 ratings provided without failing validation, then redirects to the previous page.")
    @ApiResponse(responseCode = "302", description = "Redirect to previous step or follow-up screen")
    @PostMapping(value = "/step/{step}", params = "direction=back")
    public String saveAndGoBack(@Parameter(description = "Rating page number from 1 to 5")
                                @PathVariable("step") int step,
                                @ModelAttribute("ratingForm") RatingStepForm form) {
        if (contentService.findRatingStep(step).isPresent()) {
            // Saves any partial valid 1-5 choices before navigating back
            assessmentService.saveRatingStep(step, form);
        }
        if (step <= 1) {
            return "redirect:/assessment/problem/followup";
        }
        return "redirect:/assessment/step/" + (step - 1);
    }

    @Operation(summary = "Validate, save ratings, and advance (or go back)", description = "Requires all 3 ratings (1-5) for direction=next and redirects to the next step. Pass direction=back to save any partial valid ratings without validation and navigate back.")
    @ApiResponse(responseCode = "302", description = "Redirect to next or previous rating step, or completion state")
    @ApiResponse(responseCode = "200", description = "Rating step HTML form with validation errors")
    @PostMapping("/step/{step}")
    public String saveAndGoNext(@Parameter(description = "Rating page number from 1 to 5")
                                @PathVariable("step") int step,
                                @Valid @ModelAttribute("ratingForm") RatingStepForm form,
                                BindingResult bindingResult,
                                Model model) {
        EducationContent.RatingStep ratingStep = contentService.findRatingStep(step).orElse(null);
        if (ratingStep == null) {
            return "redirect:/assessment/step/1";
        }

        if (bindingResult.hasErrors()) {
            populateRatingModel(model, ratingStep);
            return "assessment/rating-step";
        }

        assessmentService.saveRatingStep(step, form);

        if (step < contentService.getTotalRatingSteps()) {
            return "redirect:/assessment/step/" + (step + 1);
        }
        // Milestone 3 will change this redirect to /results
        return "redirect:/assessment/step/" + step + "?done";
    }

    private void populateRatingModel(Model model, EducationContent.RatingStep ratingStep) {
        model.addAttribute("ratingStep", ratingStep);
        model.addAttribute("scale", contentService.getContent().getScale());
        model.addAttribute("totalSteps", contentService.getTotalRatingSteps());
        model.addAttribute("stepper", assessmentService.buildStepper("step-" + ratingStep.getStep()));
        model.addAttribute("assessmentComplete", assessmentService.isAssessmentComplete());
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
