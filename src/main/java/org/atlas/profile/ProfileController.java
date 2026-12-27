package org.atlas.profile;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.atlas.assessment.AssessmentService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@Tag(name = "Profile", description = "NGO profile creation and updates (requires login)")
public class ProfileController {

    private final ProfileService profileService;
    private final AssessmentService assessmentService;

    public ProfileController(ProfileService profileService, AssessmentService assessmentService) {
        this.profileService = profileService;
        this.assessmentService = assessmentService;
    }

    @ModelAttribute("internetOptions")
    public InternetQuality[] internetOptions() {
        return InternetQuality.values();
    }

    @ModelAttribute("smartphoneOptions")
    public SmartphoneAccess[] smartphoneOptions() {
        return SmartphoneAccess.values();
    }

    @Operation(summary = "Show NGO profile form", description = "Loads the single saved NGO profile and current 8-step stepper state.")
    @ApiResponse(responseCode = "200", description = "Profile HTML form")
    @GetMapping("/profile")
    public String showProfile(Model model) {
        model.addAttribute("profileForm", profileService.loadForm());
        model.addAttribute("stepper", assessmentService.buildStepper("profile"));
        return "profile/form";
    }

    @Operation(summary = "Save NGO profile", description = "Validates and persists the NGO profile (education sector only). Set direction=next to continue to /assessment/problem.")
    @ApiResponse(responseCode = "302", description = "Redirect to /profile?saved or /assessment/problem")
    @ApiResponse(responseCode = "200", description = "Profile HTML form with validation errors")
    @PostMapping("/profile")
    public String saveProfile(@Valid @ModelAttribute("profileForm") ProfileForm form,
                              BindingResult bindingResult,
                              @RequestParam(name = "direction", defaultValue = "stay") String direction,
                              Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("stepper", assessmentService.buildStepper("profile"));
            return "profile/form";
        }
        profileService.save(form);
        if ("next".equals(direction)) {
            return "redirect:/assessment/problem";
        }
        return "redirect:/profile?saved";
    }
}
