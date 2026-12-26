package org.atlas;

import org.atlas.auth.AuthService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    private final AuthService authService;

    public HomeController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Entry route: sends signed-in users to their profile,
     * first-time visitors to /signup, and returning visitors to /login.
     */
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
