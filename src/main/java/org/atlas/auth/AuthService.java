package org.atlas.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Handles multi-user account registration with unique normalized emails and BCrypt password hashing.
 */
@Service
public class AuthService {

    public static final int MAX_BCRYPT_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;
    private final Object registrationLock = new Object();

    /** Convenience constructor retained for unit tests without a transaction manager. */
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this(userRepository, passwordEncoder, null);
    }

    @Autowired
    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    /**
     * Registers a new user account with a unique case-insensitive email.
     * Serializes registration around the transaction boundary so concurrent signups
     * for the same email return a clean DuplicateEmailException.
     */
    public User register(SignupForm form) {
        if (form == null || form.getEmail() == null || form.getEmail().isBlank()) {
            throw new IllegalArgumentException("Email address is required.");
        }
        if (form.getPassword() == null || form.getPassword().isBlank()) {
            throw new IllegalArgumentException("Password is required.");
        }
        if (form.getPassword().getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_BYTES) {
            throw new IllegalArgumentException("Password must be 72 UTF-8 bytes or fewer.");
        }

        synchronized (registrationLock) {
            try {
                if (transactionTemplate == null) {
                    return registerInsideTransaction(form);
                }
                return transactionTemplate.execute(status -> registerInsideTransaction(form));
            } catch (DataIntegrityViolationException ex) {
                throw new DuplicateEmailException("An account with this email already exists.", ex);
            }
        }
    }

    @Transactional(readOnly = true)
    public User requireUser(Long userId) {
        if (userId == null) {
            throw new AccessDeniedException("Authentication required.");
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new AccessDeniedException("Account not found."));
    }

    private User registerInsideTransaction(SignupForm form) {
        String normalizedEmail = form.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.findByEmailIgnoreCase(normalizedEmail).isPresent()) {
            throw new DuplicateEmailException("An account with this email already exists.");
        }

        String passwordHash = passwordEncoder.encode(form.getPassword());
        User saved = userRepository.save(new User(normalizedEmail, passwordHash));
        userRepository.flush();
        return saved;
    }
}
