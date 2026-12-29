package org.atlas.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Locale;
import org.atlas.common.SnapshotCache;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces:
 * 1. No caching of authenticated screens or exports (so browser back/cache cannot show private data).
 * 2. Re-login when the app is opened (/), when /login or /signup is opened, on browser reload
 *    (Cache-Control: max-age=0 / no-cache or Pragma: no-cache), or on direct new-tab navigation
 *    (Sec-Fetch-Site: none to a protected GET route).
 * 3. Allows the immediate single GET following an authenticated POST/302 redirect (including POST /login),
 *    because Chromium preserves Cache-Control: max-age=0 across POST -> 302 PRG redirects.
 */
public class SessionPolicyFilter extends OncePerRequestFilter {

    public static final String ALLOW_NEXT_GET_ATTR = "atlas.allow_post_redirect_get";

    private final SnapshotCache snapshotCache;

    public SessionPolicyFilter(SnapshotCache snapshotCache) {
        this.snapshotCache = snapshotCache;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        String path = stripContextPath(uri, request.getContextPath());
        String method = request.getMethod();

        if (isStaticAsset(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Prevent browsers/proxies from caching HTML screens or summary exports.
        applyNoCacheHeaders(response);

        if ("GET".equalsIgnoreCase(method) && isAuthenticated()) {
            boolean openingEntry = "/".equals(path);
            boolean openingAuthPage = "/login".equals(path) || "/signup".equals(path);

            if (openingAuthPage) {
                clearSession(request, response);
                filterChain.doFilter(request, response);
                return;
            }

            if (openingEntry) {
                clearSession(request, response);
                response.sendRedirect(request.getContextPath() + "/login");
                return;
            }

            boolean allowPrgRedirect = consumePrgRedirectFlag(request);
            boolean browserReload = isReloadRequest(request);
            boolean directNewTabOpen = isDirectNavigation(request) && !"/error".equals(path);

            if (!allowPrgRedirect && (browserReload || directNewTabOpen)) {
                clearSession(request, response);
                response.sendRedirect(request.getContextPath() + "/login");
                return;
            }
        }

        filterChain.doFilter(request, response);

        // Mark only genuine authenticated POST -> 3xx PRG redirects (never /logout or 400 validation errors).
        if ("POST".equalsIgnoreCase(method)
                && !"/logout".equals(path)
                && response.getStatus() >= 300
                && response.getStatus() < 400
                && isAuthenticated()) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.setAttribute(ALLOW_NEXT_GET_ATTR, Boolean.TRUE);
            }
        }
    }

    private boolean consumePrgRedirectFlag(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        Object flag = session.getAttribute(ALLOW_NEXT_GET_ATTR);
        if (Boolean.TRUE.equals(flag)) {
            session.removeAttribute(ALLOW_NEXT_GET_ATTR);
            return true;
        }
        return false;
    }

    private boolean isAuthenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    private boolean isReloadRequest(HttpServletRequest request) {
        String cacheControl = request.getHeader("Cache-Control");
        if (cacheControl != null) {
            String lower = cacheControl.toLowerCase(Locale.ROOT);
            if (lower.contains("max-age=0") || lower.contains("no-cache")) {
                return true;
            }
        }
        String pragma = request.getHeader("Pragma");
        return pragma != null && pragma.toLowerCase(Locale.ROOT).contains("no-cache");
    }

    private boolean isDirectNavigation(HttpServletRequest request) {
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        return fetchSite != null && "none".equalsIgnoreCase(fetchSite.trim());
    }

    private void clearSession(HttpServletRequest request, HttpServletResponse response) {
        snapshotCache.clear(request);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();

        Cookie deleteCookie = new Cookie("JSESSIONID", "");
        String ctxPath = request.getContextPath();
        deleteCookie.setPath((ctxPath == null || ctxPath.isEmpty()) ? "/" : ctxPath);
        deleteCookie.setMaxAge(0);
        deleteCookie.setHttpOnly(true);
        deleteCookie.setSecure(request.isSecure());
        deleteCookie.setAttribute("SameSite", "Lax");
        response.addCookie(deleteCookie);

        response.setHeader("Clear-Site-Data", "\"cache\", \"storage\"");
    }

    public static void applyNoCacheHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);
    }

    private boolean isStaticAsset(String path) {
        return path.startsWith("/css/") || "/favicon.ico".equals(path);
    }

    private String stripContextPath(String uri, String contextPath) {
        if (uri == null || uri.isEmpty()) {
            return "/";
        }
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            String stripped = uri.substring(contextPath.length());
            return stripped.isEmpty() ? "/" : stripped;
        }
        return uri;
    }
}
