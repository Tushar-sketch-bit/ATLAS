package org.atlas.theme;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Pure server-side light/dark theme toggle (zero JavaScript).
 * Persists preference in an HttpOnly cookie so it survives page reloads and restarts.
 */
@Controller
public class ThemeController {

    public static final String COOKIE_NAME = "atlas_theme";
    public static final String DARK = "dark";
    public static final String LIGHT = "light";
    private static final int THIRTY_DAYS_SECONDS = 30 * 24 * 60 * 60;

    @PostMapping("/theme/toggle")
    public String toggleTheme(@RequestParam(name = "returnTo", defaultValue = "/") String returnTo,
                              HttpServletRequest request,
                              HttpServletResponse response) {
        String current = resolveTheme(request);
        String next = DARK.equals(current) ? LIGHT : DARK;

        Cookie cookie = new Cookie(COOKIE_NAME, next);
        cookie.setPath("/");
        cookie.setMaxAge(THIRTY_DAYS_SECONDS);
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);

        return "redirect:" + sanitizeLocalPath(returnTo);
    }

    public static String resolveTheme(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (COOKIE_NAME.equals(cookie.getName()) && LIGHT.equals(cookie.getValue())) {
                    return LIGHT;
                }
            }
        }
        return DARK;
    }

    public static String sanitizeLocalPath(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        for (int i = 0; i < path.length(); i++) {
            char ch = path.charAt(i);
            if (ch < 0x20 || ch == 0x7f || ch == '\\') {
                return "/";
            }
        }
        String trimmed = path.trim();
        // Prevent open redirects: allow only single-leading-slash relative paths
        if (!trimmed.startsWith("/") || trimmed.startsWith("//") || trimmed.contains("://")) {
            return "/";
        }
        return trimmed;
    }
}
