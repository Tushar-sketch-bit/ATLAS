package org.atlas.auth;

import java.util.Optional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Reads the authenticated user identity strictly from the server-side security context.
 * Never trusts user IDs from query parameters, form fields, or headers.
 */
@Service
public class CurrentUserService {

    public Optional<Long> findCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof AtlasUserPrincipal atlasUser && atlasUser.getUserId() != null) {
            return Optional.of(atlasUser.getUserId());
        }
        return Optional.empty();
    }

    public Long requireCurrentUserId() {
        return findCurrentUserId()
                .orElseThrow(() -> new AccessDeniedException("Authentication required."));
    }

    public boolean isAuthenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    public String currentEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            return auth.getName();
        }
        return "";
    }
}
