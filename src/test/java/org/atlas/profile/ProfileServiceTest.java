package org.atlas.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProfileServiceTest {

    @Test
    void savesAndUpdatesSingleProfileRow() {
        NgoProfileRepository repository = mock(NgoProfileRepository.class);
        ProfileService service = new ProfileService(repository);
        NgoProfile existing = new NgoProfile();

        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(existing));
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

        NgoProfile saved = service.save(form);

        assertEquals("Udaan Learning Collective", saved.getName());
        assertEquals("education", saved.getSector());
        assertEquals(InternetQuality.WEAK, saved.getInternet());
        assertEquals(SmartphoneAccess.FEW, saved.getSmartphones());
        assertNull(saved.getFocusAreas());
        assertEquals("Marathi, Hindi", saved.getLanguages());
        verify(repository).save(existing);
    }

    @Test
    void rejectsPlannedNonEducationSectors() {
        NgoProfileRepository repository = mock(NgoProfileRepository.class);
        ProfileService service = new ProfileService(repository);

        ProfileForm form = new ProfileForm();
        form.setName("Health Trust");
        form.setSize("1-5 staff");
        form.setLocation("Pune");
        form.setSector("health");
        form.setInternet(InternetQuality.GOOD);
        form.setSmartphones(SmartphoneAccess.MOST);

        assertThrows(IllegalArgumentException.class, () -> service.save(form));
    }
}
