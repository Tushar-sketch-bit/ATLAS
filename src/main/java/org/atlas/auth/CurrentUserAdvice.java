package org.atlas.auth;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Exposes lightweight navigation flags to Thymeleaf templates
 * without querying the database on every request.
 */
@ControllerAdvice
public class CurrentUserAdvice {

    private final CurrentUserService currentUserService;

    public CurrentUserAdvice(CurrentUserService currentUserService) {
        this.currentUserService = currentUserService;
    }

    @ModelAttribute("isAuthenticated")
    public boolean isAuthenticated() {
        return currentUserService.isAuthenticated();
    }

    @ModelAttribute("currentEmail")
    public String currentEmail() {
        return currentUserService.currentEmail();
    }
}
