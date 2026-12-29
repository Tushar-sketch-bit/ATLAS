package org.atlas.theme;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Exposes currentTheme ("dark" or "light") and currentPath to all Thymeleaf layouts.
 */
@ControllerAdvice
public class ThemeAdvice {

    @ModelAttribute("currentTheme")
    public String currentTheme(HttpServletRequest request) {
        return ThemeController.resolveTheme(request);
    }

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isBlank() || uri.startsWith("/error")) {
            return "/";
        }
        String query = request.getQueryString();
        String candidate = (query != null && !query.isBlank()) ? uri + "?" + query : uri;
        return ThemeController.sanitizeLocalPath(candidate);
    }
}
