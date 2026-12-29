package org.atlas.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.atlas.auth.AuthService;
import org.atlas.auth.User;
import org.junit.jupiter.api.Test;

class ProfileServiceTest {

    @Test
    void savesAndUpdatesOwnedProfileRow() {
        NgoProfileRepository repository = mock(NgoProfileRepository.class);
        AuthService authService = mock(AuthService.class);
        User owner = new User("lead@ngo.org", "hash");
        when(authService.requireUser(1L)).thenReturn(owner);

        ProfileService service = new ProfileService(repository, authService);
        NgoProfile existing = new NgoProfile();
        existing.setOwner(owner);

        when(repository.findByOwnerId(1L)).thenReturn(Optional.of(existing));
        when(repository.save(any(NgoProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileForm form = new ProfileForm();
        form.setName("  Udaan Learning Collective ");
        form.setSize("6-15 staff");
        form.setLocation("Wardha");
        form.setSector("education");
        form.setInternet(InternetQuality.WEAK);
        form.setSmartphones(SmartphoneAccess.FEW);
        form.setFocusAreas("   ");
        form.setLanguages("Marathi, Hindi");

        NgoProfile saved = service.save(1L, form);

        assertEquals("Udaan Learning Collective", saved.getName());
        assertEquals("education", saved.getSector());
        assertEquals(InternetQuality.WEAK, saved.getInternet());
        assertEquals(SmartphoneAccess.FEW, saved.getSmartphones());
        assertNull(saved.getFocusAreas());
        assertEquals("Marathi, Hindi", saved.getLanguages());
        assertEquals(owner, saved.getOwner());
        verify(repository).save(existing);
    }

    @Test
    void rejectsPlannedNonEducationSectors() {
        NgoProfileRepository repository = mock(NgoProfileRepository.class);
        AuthService authService = mock(AuthService.class);
        ProfileService service = new ProfileService(repository, authService);

        ProfileForm form = new ProfileForm();
        form.setName("Health Trust");
        form.setSize("1-5 staff");
        form.setLocation("Pune");
        form.setSector("health");
        form.setInternet(InternetQuality.GOOD);
        form.setSmartphones(SmartphoneAccess.MOST);

        assertThrows(IllegalArgumentException.class, () -> service.save(1L, form));
    }
}
