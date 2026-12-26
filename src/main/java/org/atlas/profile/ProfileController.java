package org.atlas.profile;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @ModelAttribute("internetOptions")
    public InternetQuality[] internetOptions() {
        return InternetQuality.values();
    }

    @ModelAttribute("smartphoneOptions")
    public SmartphoneAccess[] smartphoneOptions() {
        return SmartphoneAccess.values();
    }

    @GetMapping("/profile")
    public String showProfile(Model model) {
        model.addAttribute("profileForm", profileService.loadForm());
        return "profile/form";
    }

    @PostMapping("/profile")
    public String saveProfile(@Valid @ModelAttribute("profileForm") ProfileForm form,
                              BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return "profile/form";
        }
        profileService.save(form);
        return "redirect:/profile?saved";
    }
}
