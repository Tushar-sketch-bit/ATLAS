package org.atlas.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    @Test
    void registersUserWithNormalizedEmailAndBcryptHash() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        AuthService service = new AuthService(repository, encoder);

        when(repository.findByEmailIgnoreCase("lead@udaan.org")).thenReturn(Optional.empty());
        when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        SignupForm form = new SignupForm();
        form.setEmail("  Lead@Udaan.ORG  ");
        form.setPassword("secretPass123");
        form.setConfirmPassword("secretPass123");

        User saved = service.register(form);

        assertEquals("lead@udaan.org", saved.getEmail());
        assertNotEquals("secretPass123", saved.getPasswordHash());
        assertTrue(encoder.matches("secretPass123", saved.getPasswordHash()));
    }

    @Test
    void rejectsDuplicateEmailRegistrationAndAllowsDifferentEmails() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        AuthService service = new AuthService(repository, encoder);

        when(repository.findByEmailIgnoreCase("first@ngo.org"))
                .thenReturn(Optional.of(new User("first@ngo.org", "hash")));
        when(repository.findByEmailIgnoreCase("second@ngo.org"))
                .thenReturn(Optional.empty());
        when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        SignupForm dup = new SignupForm();
        dup.setEmail("FIRST@ngo.org");
        dup.setPassword("secretPass123");
        dup.setConfirmPassword("secretPass123");

        assertThrows(DuplicateEmailException.class, () -> service.register(dup));
        verify(repository, never()).save(any(User.class));

        SignupForm second = new SignupForm();
        second.setEmail("second@ngo.org");
        second.setPassword("secretPass123");
        second.setConfirmPassword("secretPass123");

        User created = service.register(second);
        assertEquals("second@ngo.org", created.getEmail());
    }
}
