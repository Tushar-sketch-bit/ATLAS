package org.atlas.auth;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpSession;
import org.atlas.common.SnapshotCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.transaction.TransactionException;

/**
 * Spring Security configuration:
 * - Multi-user BCrypt authentication with CSRF protection on all state-changing forms
 * - No remember-me / persistent auth cookies
 * - Fresh login enforced on reopen/reload via SessionPolicyFilter
 * - Logout clears session snapshots, browser cache/storage, and JSESSIONID
 * - Distinguishes database outages from wrong credentials on login failure
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationFailureHandler atlasAuthenticationFailureHandler() {
        return (request, response, exception) -> {
            if (hasDatabaseCause(exception)) {
                log.error("Login aborted because database is unavailable ({})",
                        exception.getClass().getSimpleName());
                response.sendRedirect(request.getContextPath() + "/login?unavailable");
                return;
            }
            response.sendRedirect(request.getContextPath() + "/login?error");
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   AuthenticationFailureHandler failureHandler,
                                                   SnapshotCache snapshotCache) throws Exception {
        LogoutHandler clearSnapshots = (request, response, auth) -> snapshotCache.clear(request);
        LogoutSuccessHandler clearCacheAndRedirect = (request, response, auth) -> {
            SessionPolicyFilter.applyNoCacheHeaders(response);
            response.setHeader("Clear-Site-Data", "\"cache\", \"storage\"");
            response.sendRedirect(request.getContextPath() + "/login?logout");
        };

        http
                .rememberMe(remember -> remember.disable())
                .addFilterAfter(new SessionPolicyFilter(snapshotCache), SecurityContextHolderFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/signup", "/login", "/theme/toggle", "/css/**", "/error").permitAll()
                        .anyRequest().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler((request, response, auth) -> {
                            HttpSession session = request.getSession(true);
                            session.setAttribute(SessionPolicyFilter.ALLOW_NEXT_GET_ATTR, Boolean.TRUE);
                            response.sendRedirect(request.getContextPath() + "/profile");
                        })
                        .failureHandler(failureHandler)
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .addLogoutHandler(clearSnapshots)
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(clearCacheAndRedirect)
                        .permitAll()
                );

        return http.build();
    }

    private boolean hasDatabaseCause(Throwable error) {
        Throwable cursor = error;
        int depth = 0;
        while (cursor != null && depth < 12) {
            if (cursor instanceof DataAccessException
                    || cursor instanceof PersistenceException
                    || cursor instanceof TransactionException) {
                return true;
            }
            cursor = cursor.getCause();
            depth++;
        }
        return false;
    }
}
