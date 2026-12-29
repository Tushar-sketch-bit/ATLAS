package org.atlas.common;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.atlas.theme.ThemeController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Central error handler for HTML routes and JSON endpoints (e.g. /v3/api-docs).
 * Maps exceptions to accurate HTTP statuses, returns safe user-facing messages,
 * and logs errors without personal data, query strings, or secrets.
 */
@ControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({
            IllegalArgumentException.class,
            MethodArgumentTypeMismatchException.class,
            BindException.class,
            MissingServletRequestParameterException.class
    })
    public Object handleBadRequest(Exception ex, HttpServletRequest request) {
        return respond(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                "Some submitted information was invalid or missing. Please check the form and try again.",
                ex,
                request,
                false
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public Object handleNotFound(NoResourceFoundException ex, HttpServletRequest request) {
        return respond(
                HttpStatus.NOT_FOUND,
                "Page not found",
                "The page you requested does not exist in ATLAS.",
                ex,
                request,
                false
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Object handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return respond(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Method not allowed",
                "This action cannot be performed with that request method.",
                ex,
                request,
                false
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public Object handleConflict(DataIntegrityViolationException ex, HttpServletRequest request) {
        return respond(
                HttpStatus.CONFLICT,
                "Conflicting update",
                "Another request updated this record at the same time. Please reload and try again.",
                ex,
                request,
                false
        );
    }

    @ExceptionHandler({
            DataAccessException.class,
            PersistenceException.class,
            TransactionException.class
    })
    public Object handleDatabaseFailure(Exception ex, HttpServletRequest request) {
        boolean safeRead = isSafeRead(request);
        String message = safeRead
                ? "The local database is temporarily unavailable. Please try again in a moment."
                : "The local database is temporarily unavailable. Your changes were not saved. Please try again.";
        return respond(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Database unavailable",
                message,
                ex,
                request,
                safeRead
        );
    }

    @ExceptionHandler(Exception.class)
    public Object handleUnexpected(Exception ex, HttpServletRequest request) throws Exception {
        // Let Spring Security keep handling authentication/access/CSRF exceptions cleanly.
        if (ex instanceof AccessDeniedException || ex instanceof AuthenticationException) {
            throw ex;
        }
        boolean safeRead = isSafeRead(request);
        String message = safeRead
                ? "An unexpected error occurred while loading this page. Your saved data is safe."
                : "An unexpected error occurred. Your changes were not saved. Please try again.";
        return respond(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong",
                message,
                ex,
                request,
                safeRead
        );
    }

    private Object respond(HttpStatus status,
                           String title,
                           String safeMessage,
                           Exception ex,
                           HttpServletRequest request,
                           boolean allowRetry) {
        String errorRef = UUID.randomUUID().toString().substring(0, 8);
        String safeMethod = sanitizeLogToken(request.getMethod());
        String safePath = sanitizePath(request.getRequestURI());

        if (status.is5xxServerError()) {
            log.error("Unhandled {} on {} {} [ref={}, type={}]",
                    status.value(), safeMethod, safePath, errorRef, ex.getClass().getSimpleName());
        } else {
            log.warn("Request rejected {} on {} {} [ref={}, type={}]",
                    status.value(), safeMethod, safePath, errorRef, ex.getClass().getSimpleName());
        }

        String retryUrl = allowRetry ? safePath : null;

        if (wantsJson(request)) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", status.value());
            body.put("error", title);
            body.put("message", safeMessage);
            body.put("errorRef", errorRef);
            body.put("path", safePath);
            return ResponseEntity.status(status)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body);
        }

        ModelAndView mav = new ModelAndView("error");
        mav.setStatus(status);
        mav.addObject("status", status.value());
        mav.addObject("errorTitle", title);
        mav.addObject("errorMessage", safeMessage);
        mav.addObject("errorRef", errorRef);
        mav.addObject("retryUrl", retryUrl);
        mav.addObject("currentTheme", ThemeController.resolveTheme(request));
        mav.addObject("currentPath", safePath);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean loggedIn = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
        mav.addObject("isAuthenticated", loggedIn);
        mav.addObject("currentEmail", loggedIn ? auth.getName() : "");
        return mav;
    }

    private boolean wantsJson(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri != null && uri.startsWith("/v3/api-docs")) {
            return true;
        }
        String accept = request.getHeader("Accept");
        if (accept == null) {
            return false;
        }
        return accept.contains(MediaType.APPLICATION_JSON_VALUE) && !accept.contains(MediaType.TEXT_HTML_VALUE);
    }

    private boolean isSafeRead(HttpServletRequest request) {
        String method = request.getMethod();
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
    }

    private String sanitizePath(String uri) {
        if (uri == null || uri.isBlank()) {
            return "/";
        }
        String cleaned = sanitizeLogToken(uri);
        int queryIdx = cleaned.indexOf('?');
        if (queryIdx >= 0) {
            cleaned = cleaned.substring(0, queryIdx);
        }
        if (!cleaned.startsWith("/") || cleaned.startsWith("//") || cleaned.contains("\\") || cleaned.contains("://")) {
            return "/";
        }
        return cleaned.length() > 160 ? cleaned.substring(0, 160) : cleaned;
    }

    private String sanitizeLogToken(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\r\\n\\t\\p{Cntrl}]", "");
    }
}
