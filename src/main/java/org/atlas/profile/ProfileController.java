package org.atlas.profile;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Optional;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.StepperModel;
import org.atlas.auth.CurrentUserService;
import org.atlas.common.ReadRetryHelper;
import org.atlas.common.SnapshotCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@Tag(name = "Profile", description = "NGO profile creation and updates scoped to the signed-in account")
public class ProfileController {

    private static final Logger log = LoggerFactory.getLogger(ProfileController.class);

    private final ProfileService profileService;
    private final AssessmentService assessmentService;
    private final CurrentUserService currentUserService;
    private final ReadRetryHelper readRetryHelper;
    private final SnapshotCache snapshotCache;

    public ProfileController(ProfileService profileService,
                             AssessmentService assessmentService,
                             CurrentUserService currentUserService,
                             ReadRetryHelper readRetryHelper,
                             SnapshotCache snapshotCache) {
        this.profileService = profileService;
        this.assessmentService = assessmentService;
        this.currentUserService = currentUserService;
        this.readRetryHelper = readRetryHelper;
        this.snapshotCache = snapshotCache;
    }

    @ModelAttribute("internetOptions")
    public InternetQuality[] internetOptions() {
        return InternetQuality.values();
    }

    @ModelAttribute("smartphoneOptions")
    public SmartphoneAccess[] smartphoneOptions() {
        return SmartphoneAccess.values();
    }

    @Operation(summary = "Show NGO profile form", description = "Loads the signed-in user's NGO profile and current 8-step stepper state.")
    @ApiResponse(responseCode = "200", description = "Profile HTML form")
    @ApiResponse(responseCode = "503", description = "Database unavailable (shows last loaded data if available in session)")
    @GetMapping("/profile")
    public String showProfile(Model model, HttpServletRequest request, HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        try {
            ProfileForm form = readRetryHelper.execute("profile.loadForm", () -> profileService.loadForm(ownerId));
            StepperModel stepper = readRetryHelper.execute("profile.buildStepper",
                    () -> assessmentService.buildStepper(ownerId, "profile"));
            snapshotCache.saveProfile(request, ownerId, form);
            model.addAttribute("profileForm", form);
            model.addAttribute("stepper", stepper);
            return "profile/form";
        } catch (DataAccessException | PersistenceException | TransactionException ex) {
            Optional<ProfileForm> lastLoaded = snapshotCache.loadProfile(request, ownerId);
            if (lastLoaded.isPresent()) {
                log.warn("Serving stale profile snapshot after read failure ({})", ex.getClass().getSimpleName());
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                model.addAttribute("profileForm", lastLoaded.get());
                model.addAttribute("staleData", true);
                model.addAttribute("staleMessage",
                        "Could not refresh your profile from the database. Showing the last loaded data, which may not be current.");
                model.addAttribute("retryUrl", "/profile");
                return "profile/form";
            }
            throw ex;
        }
    }

    @Operation(summary = "Save NGO profile", description = "Validates and persists the signed-in user's NGO profile (education sector only). Set direction=next to continue to /assessment/problem.")
    @ApiResponse(responseCode = "302", description = "Redirect to /profile?saved or /assessment/problem")
    @ApiResponse(responseCode = "400", description = "Profile HTML form with validation errors")
    @PostMapping("/profile")
    public String saveProfile(@Valid @ModelAttribute("profileForm") ProfileForm form,
                              BindingResult bindingResult,
                              @RequestParam(name = "direction", defaultValue = "stay") String direction,
                              Model model,
                              HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("stepper", readRetryHelper.execute("profile.buildStepper",
                    () -> assessmentService.buildStepper(ownerId, "profile")));
            return "profile/form";
        }
        profileService.save(ownerId, form);
        if ("next".equals(direction)) {
            return "redirect:/assessment/problem";
        }
        return "redirect:/profile?saved";
    }
}
