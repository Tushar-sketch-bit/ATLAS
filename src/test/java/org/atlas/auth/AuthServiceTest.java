package org.atlas.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    @Test
    void registersFirstUserWithNormalizedEmailAndBcryptHash() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        AuthService service = new AuthService(repository, encoder);

        when(repository.count()).thenReturn(0L);
        when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        SignupForm form = new SignupForm();
        form.setEmail("  Lead@Udaan.ORG  ");
        form.setPassword("secretPass123");
        form.setConfirmPassword("secretPass123");

        User saved = service.register(form);

        assertEquals("lead@udaan.org", saved.getEmail());
        assertNotEquals("secretPass123", saved.getPasswordHash());
        assertTrue(encoder.matches("secretPass123", saved.getPasswordHash()));
        assertTrue(service.isRegistrationOpen());
    }

    @Test
    void blocksSecondAccountRegistration() {
        UserRepository repository = mock(UserRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        AuthService service = new AuthService(repository, encoder);

        when(repository.count()).thenReturn(1L);

        SignupForm form = new SignupForm();
        form.setEmail("second@ngo.org");
        form.setPassword("secretPass123");
        form.setConfirmPassword("secretPass123");

        assertFalse(service.isRegistrationOpen());
        assertThrows(IllegalStateException.class, () -> service.register(form));
        verify(repository, never()).save(any(User.class));
    }
}
