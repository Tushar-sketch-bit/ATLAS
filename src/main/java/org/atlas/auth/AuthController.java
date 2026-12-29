package org.atlas.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
@Tag(name = "Auth", description = "Multi-user sign-up and login screens")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "Show sign-up form", description = "Allows creating a new ATLAS account with a unique email and BCrypt-hashed password.")
    @ApiResponse(responseCode = "200", description = "Sign-up HTML form")
    @GetMapping("/signup")
    public String showSignup(Model model) {
        model.addAttribute("signupForm", new SignupForm());
        return "auth/signup";
    }

    @Operation(summary = "Create a new NGO account", description = "Validates unique email and password, hashes password with BCrypt, and redirects to /login?registered.")
    @ApiResponse(responseCode = "302", description = "Redirect to /login?registered")
    @ApiResponse(responseCode = "400", description = "Sign-up HTML form with validation errors")
    @ApiResponse(responseCode = "409", description = "Email address is already registered")
    @PostMapping("/signup")
    public String handleSignup(@Valid @ModelAttribute("signupForm") SignupForm form,
                               BindingResult bindingResult,
                               HttpServletResponse response) {
        if (form.getPassword() != null
                && form.getPassword().getBytes(StandardCharsets.UTF_8).length > AuthService.MAX_BCRYPT_BYTES) {
            bindingResult.rejectValue("password", "password.bytes",
                    "Password must be 72 bytes or fewer (shorten or avoid many special symbols).");
        }

        if (form.getPassword() != null
                && form.getConfirmPassword() != null
                && !form.getPassword().equals(form.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch", "Passwords do not match.");
        }

        if (bindingResult.hasErrors()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "auth/signup";
        }

        try {
            authService.register(form);
        } catch (DuplicateEmailException ex) {
            log.info("Signup rejected because the email is already registered.");
            bindingResult.rejectValue("email", "email.duplicate", "An account with this email already exists.");
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return "auth/signup";
        }

        return "redirect:/login?registered";
    }

    @Operation(summary = "Show login form", description = "Public Spring Security login page with Log in and Sign up options. Submit credentials to POST /login.")
    @ApiResponse(responseCode = "200", description = "Login HTML form")
    @GetMapping("/login")
    public String showLogin() {
        return "auth/login";
    }
}
