package org.atlas.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
@Tag(name = "Auth", description = "Single-account sign-up and login screens")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "Show sign-up form", description = "Available only before the first account is created; redirects to /login?closed afterwards.")
    @ApiResponse(responseCode = "200", description = "Sign-up HTML form")
    @ApiResponse(responseCode = "302", description = "Redirect to /login?closed when registration is closed")
    @GetMapping("/signup")
    public String showSignup(Model model) {
        if (!authService.isRegistrationOpen()) {
            return "redirect:/login?closed";
        }
        model.addAttribute("signupForm", new SignupForm());
        return "auth/signup";
    }

    @Operation(summary = "Create the single NGO account", description = "Validates email/password, hashes password with BCrypt, and redirects to /login?registered.")
    @ApiResponse(responseCode = "302", description = "Redirect to /login?registered or /login?closed")
    @ApiResponse(responseCode = "200", description = "Sign-up HTML form with validation errors")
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

    @Operation(summary = "Show login form", description = "Public Spring Security login page. Submit credentials to POST /login.")
    @ApiResponse(responseCode = "200", description = "Login HTML form")
    @GetMapping("/login")
    public String showLogin() {
        return "auth/login";
    }
}
