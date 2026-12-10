package application;

import domain.model.StoredProfile;
import java.io.IOException;
import java.util.List;

/** Stores identities, credentials and completed profile data. */
public interface ProfileRepository {
    List<StoredProfile> load() throws IOException;

    /**
     * Stores one new profile without updating existing profiles.
     * @throws IllegalStateException if the profile ID already exists
     */
    void insert(StoredProfile profile) throws IOException;

    void save(List<StoredProfile> profiles) throws IOException;

    default List<ChipHistoryEntry> loadChipHistory(String profileId) throws IOException {
        return List.of();
    }
}
