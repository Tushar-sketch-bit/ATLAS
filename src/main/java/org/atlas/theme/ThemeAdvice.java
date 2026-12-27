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
        String query = request.getQueryString();
        if (query != null && !query.isBlank()) {
            return uri + "?" + query;
        }
        return uri == null || uri.isBlank() ? "/" : uri;
    }
}
