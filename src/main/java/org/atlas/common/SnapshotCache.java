package org.atlas.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.List;
import java.util.Optional;
import org.atlas.profile.ProfileForm;
import org.atlas.result.ResultSummary;
import org.atlas.tracker.ActionItemSnapshot;
import org.springframework.stereotype.Component;

/**
 * Stores the last successfully loaded read snapshots in the authenticated user's
 * server-side HttpSession, tagged with ownerId so one user can never read another's snapshot.
 * Cleared on logout. Never stores mock data and never replaces failed writes.
 */
@Component
public class SnapshotCache {

    private static final String KEY_PROFILE = "atlas.snapshot.profile";
    private static final String KEY_RESULTS = "atlas.snapshot.results";
    private static final String KEY_TRACKER = "atlas.snapshot.tracker";

    public void saveProfile(HttpServletRequest request, Long ownerId, ProfileForm form) {
        if (ownerId == null) {
            return;
        }
        request.getSession(true).setAttribute(KEY_PROFILE, new OwnedSnapshot<>(ownerId, copyProfileForm(form)));
    }

    public Optional<ProfileForm> loadProfile(HttpServletRequest request, Long ownerId) {
        return getOwned(request, KEY_PROFILE, ownerId, ProfileForm.class).map(this::copyProfileForm);
    }

    public void saveResults(HttpServletRequest request, Long ownerId, ResultSummary summary) {
        if (ownerId == null) {
            return;
        }
        request.getSession(true).setAttribute(KEY_RESULTS, new OwnedSnapshot<>(ownerId, summary));
    }

    public Optional<ResultSummary> loadResults(HttpServletRequest request, Long ownerId) {
        return getOwned(request, KEY_RESULTS, ownerId, ResultSummary.class);
    }

    public void saveTracker(HttpServletRequest request, Long ownerId, List<ActionItemSnapshot> items) {
        if (ownerId == null) {
            return;
        }
        request.getSession(true).setAttribute(KEY_TRACKER, new OwnedSnapshot<>(ownerId, List.copyOf(items)));
    }

    @SuppressWarnings("unchecked")
    public Optional<List<ActionItemSnapshot>> loadTracker(HttpServletRequest request, Long ownerId) {
        if (ownerId == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        Object raw = session.getAttribute(KEY_TRACKER);
        if (raw instanceof OwnedSnapshot<?> snap && ownerId.equals(snap.ownerId()) && snap.value() instanceof List<?> list) {
            return Optional.of((List<ActionItemSnapshot>) list);
        }
        return Optional.empty();
    }

    public void clear(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(KEY_PROFILE);
            session.removeAttribute(KEY_RESULTS);
            session.removeAttribute(KEY_TRACKER);
        }
    }

    private <T> Optional<T> getOwned(HttpServletRequest request, String key, Long ownerId, Class<T> type) {
        if (ownerId == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        Object raw = session.getAttribute(key);
        if (raw instanceof OwnedSnapshot<?> snap && ownerId.equals(snap.ownerId()) && type.isInstance(snap.value())) {
            return Optional.of(type.cast(snap.value()));
        }
        return Optional.empty();
    }

    private ProfileForm copyProfileForm(ProfileForm src) {
        ProfileForm copy = new ProfileForm();
        copy.setName(src.getName());
        copy.setSize(src.getSize());
        copy.setFocusAreas(src.getFocusAreas());
        copy.setLocation(src.getLocation());
        copy.setSector(src.getSector());
        copy.setTechSupport(src.getTechSupport());
        copy.setInternet(src.getInternet());
        copy.setLanguages(src.getLanguages());
        copy.setSmartphones(src.getSmartphones());
        copy.setDonorReports(src.getDonorReports());
        return copy;
    }

    private record OwnedSnapshot<T>(long ownerId, T value) implements Serializable {
    }
}
