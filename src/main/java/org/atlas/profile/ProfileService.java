package org.atlas.profile;

import java.util.Optional;
import org.atlas.auth.AuthService;
import org.atlas.auth.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ProfileService {

    public static final String ACTIVE_SECTOR = "education";
    private static final int LOCK_STRIPES = 64;

    private final NgoProfileRepository profileRepository;
    private final AuthService authService;
    private final TransactionTemplate transactionTemplate;
    private final Object[] locks = createLocks();

    /** Convenience constructor retained for unit tests without a transaction manager. */
    public ProfileService(NgoProfileRepository profileRepository, AuthService authService) {
        this(profileRepository, authService, null);
    }

    @Autowired
    public ProfileService(NgoProfileRepository profileRepository,
                          AuthService authService,
                          PlatformTransactionManager transactionManager) {
        this.profileRepository = profileRepository;
        this.authService = authService;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public Optional<NgoProfile> findProfile(Long ownerId) {
        if (ownerId == null) {
            return Optional.empty();
        }
        return profileRepository.findByOwnerId(ownerId);
    }

    @Transactional(readOnly = true)
    public ProfileForm loadForm(Long ownerId) {
        ProfileForm form = new ProfileForm();
        findProfile(ownerId).ifPresent(profile -> {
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
     * Creates or updates the authenticated owner's single NGO profile row.
     * Serializes writes per owner around the transaction boundary so concurrent initial saves
     * for the same account cannot insert duplicate rows.
     */
    public NgoProfile save(Long ownerId, ProfileForm form) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Owner account is required.");
        }
        if (form == null || !ACTIVE_SECTOR.equals(form.getSector())) {
            throw new IllegalArgumentException("Only the Education sector is available in this prototype.");
        }

        synchronized (lockFor(ownerId)) {
            if (transactionTemplate == null) {
                return saveInsideTransaction(ownerId, form);
            }
            return transactionTemplate.execute(status -> saveInsideTransaction(ownerId, form));
        }
    }

    private NgoProfile saveInsideTransaction(Long ownerId, ProfileForm form) {
        User owner = authService.requireUser(ownerId);
        NgoProfile profile = profileRepository.findByOwnerId(ownerId).orElseGet(() -> {
            NgoProfile created = new NgoProfile();
            created.setOwner(owner);
            return created;
        });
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

        NgoProfile saved = profileRepository.save(profile);
        profileRepository.flush();
        return saved;
    }

    private Object lockFor(Long ownerId) {
        return locks[Math.floorMod(ownerId.hashCode(), locks.length)];
    }

    private static Object[] createLocks() {
        Object[] arr = new Object[LOCK_STRIPES];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = new Object();
        }
        return arr;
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
