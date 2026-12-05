package application;

import domain.model.CompletedStatistics;
import domain.model.StoredProfile;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Stores identities, credentials and completed profile data. */
public interface ProfileRepository {
    List<StoredProfile> load() throws IOException;

    /**
     * Stores one new profile without updating existing profiles.
     * @throws IllegalStateException if the profile ID already exists
     */
    void insert(StoredProfile profile) throws IOException;

    void save(List<StoredProfile> profiles) throws IOException;

    /**
     * Merges a completed hand into each named profile as one write.
     * The snapshot implementation requires exclusive writer access.
     */
    default void mergeCompletedHands(Map<String, CompletedStatistics> handsByProfileId)
            throws IOException {
        List<StoredProfile> profiles = new ArrayList<>(load());
        boolean changed = false;
        for (Map.Entry<String, CompletedStatistics> hand : handsByProfileId.entrySet()) {
            int index = profileIndex(profiles, hand.getKey());
            StoredProfile profile = profiles.get(index);
            CompletedStatistics previous = profile.getStatistics();
            CompletedStatistics merged = previous.addHand(hand.getValue());
            if (merged != previous) {
                profiles.set(index, new StoredProfile(profile.getProfile(),
                        profile.getPasswordHash(), merged, profile.getChipBalance()));
                changed = true;
            }
        }
        if (changed) {
            save(List.copyOf(profiles));
        }
    }

    private static int profileIndex(List<StoredProfile> profiles, String profileId) {
        for (int index = 0; index < profiles.size(); index++) {
            if (profiles.get(index).getProfile().getProfileId().equals(profileId)) {
                return index;
            }
        }
        throw new IllegalArgumentException("The authenticated account no longer exists.");
    }

    default List<ChipHistoryEntry> loadChipHistory(String profileId) throws IOException {
        return List.of();
    }
}
