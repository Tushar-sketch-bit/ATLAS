package org.atlas.profile;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {

    public static final String ACTIVE_SECTOR = "education";

    private final NgoProfileRepository profileRepository;

    public ProfileService(NgoProfileRepository profileRepository) {
        this.profileRepository = profileRepository;
    }

    @Transactional(readOnly = true)
    public Optional<NgoProfile> findProfile() {
        return profileRepository.findFirstByOrderByIdAsc();
    }

    @Transactional(readOnly = true)
    public ProfileForm loadForm() {
        ProfileForm form = new ProfileForm();
        profileRepository.findFirstByOrderByIdAsc().ifPresent(profile -> {
            form.setName(profile.getName());
            form.setSize(profile.getSize());
            form.setFocusAreas(profile.getFocusAreas());
            form.setLocation(profile.getLocation());
            form.setSector(profile.getSector());
            form.setTechSupport(profile.getTechSupport());
            form.setInternet(profile.getInternet());
            form.setLanguages(profile.getLanguages());
            form.setSmartphones(profile.getSmartphones());
            form.setDonorReports(profile.getDonorReports());
        });
        return form;
    }

    /**
     * Creates or updates the single NGO profile row.
     * Guards against non-education sectors even if a request bypasses the HTML form.
     */
    @Transactional
    public NgoProfile save(ProfileForm form) {
        if (!ACTIVE_SECTOR.equals(form.getSector())) {
            throw new IllegalArgumentException("Only the Education sector is available in this prototype.");
        }

        NgoProfile profile = profileRepository.findFirstByOrderByIdAsc().orElseGet(NgoProfile::new);
        profile.setName(trimToEmpty(form.getName()));
        profile.setSize(trimToEmpty(form.getSize()));
        profile.setFocusAreas(trimToNull(form.getFocusAreas()));
        profile.setLocation(trimToEmpty(form.getLocation()));
        profile.setSector(ACTIVE_SECTOR);
        profile.setTechSupport(trimToNull(form.getTechSupport()));
        profile.setInternet(form.getInternet());
        profile.setLanguages(trimToNull(form.getLanguages()));
        profile.setSmartphones(form.getSmartphones());
        profile.setDonorReports(trimToNull(form.getDonorReports()));

        return profileRepository.save(profile);
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
