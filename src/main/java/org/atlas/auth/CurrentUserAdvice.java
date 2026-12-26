package org.atlas.auth;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Exposes lightweight navigation flags to Thymeleaf templates
 * without adding extra security dialect dependencies.
 */
@ControllerAdvice
public class CurrentUserAdvice {

    private final AuthService authService;

    public CurrentUserAdvice(AuthService authService) {
        this.authService = authService;
    }

    @ModelAttribute("isAuthenticated")
    public boolean isAuthenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    @ModelAttribute("currentEmail")
    public String currentEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            return auth.getName();
        }
        return "";
    }

    @ModelAttribute("registrationOpen")
    public boolean registrationOpen() {
        return authService.isRegistrationOpen();
    }
}
