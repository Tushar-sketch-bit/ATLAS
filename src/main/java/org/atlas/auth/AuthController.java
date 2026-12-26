package org.atlas.auth;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/signup")
    public String showSignup(Model model) {
        if (!authService.isRegistrationOpen()) {
            return "redirect:/login?closed";
        }
        model.addAttribute("signupForm", new SignupForm());
        return "auth/signup";
    }

    @PostMapping("/signup")
    public String handleSignup(@Valid @ModelAttribute("signupForm") SignupForm form,
                               BindingResult bindingResult,
                               Model model) {
        if (!authService.isRegistrationOpen()) {
            return "redirect:/login?closed";
        }

        if (form.getPassword() != null
                && form.getConfirmPassword() != null
                && !form.getPassword().equals(form.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch", "Passwords do not match.");
        }

        if (bindingResult.hasErrors()) {
            return "auth/signup";
        }

        try {
            authService.register(form);
        } catch (IllegalStateException ex) {
            return "redirect:/login?closed";
        } catch (RuntimeException ex) {
            model.addAttribute("errorMessage", "Could not create your account. Please try again.");
            return "auth/signup";
        }

        return "redirect:/login?registered";
    }

    @GetMapping("/login")
    public String showLogin() {
        return "auth/login";
    }
}
