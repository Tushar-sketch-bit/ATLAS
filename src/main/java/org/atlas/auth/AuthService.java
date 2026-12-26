package org.atlas.auth;

import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles single-account registration with BCrypt password hashing.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Registration stays open only until the first account is created.
     */
    @Transactional(readOnly = true)
    public boolean isRegistrationOpen() {
        return userRepository.count() == 0;
    }

    @Transactional
    public User register(SignupForm form) {
        if (userRepository.count() > 0) {
            throw new IllegalStateException("An account already exists for this workspace.");
        }

        String normalizedEmail = form.getEmail().trim().toLowerCase(Locale.ROOT);
        String passwordHash = passwordEncoder.encode(form.getPassword());
        return userRepository.save(new User(normalizedEmail, passwordHash));
    }
}
