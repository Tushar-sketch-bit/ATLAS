package org.atlas;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.atlas.auth.AuthService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@Tag(name = "Home", description = "Entry redirect route")
public class HomeController {

    private final AuthService authService;

    public HomeController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Entry route: sends signed-in users to their profile,
     * first-time visitors to /signup, and returning visitors to /login.
     */
    @Operation(summary = "Entry redirect", description = "Redirects to /profile when logged in, /signup when no account exists yet, or /login otherwise.")
    @ApiResponse(responseCode = "302", description = "Redirect to next entry page")
    @GetMapping("/")
    public String home(Authentication authentication) {
        boolean loggedIn = authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);

        if (loggedIn) {
            return "redirect:/profile";
        }
        return authService.isRegistrationOpen() ? "redirect:/signup" : "redirect:/login";
    }
}
