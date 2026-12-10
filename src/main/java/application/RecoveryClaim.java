package application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;

/** One account's completed challenge, dated in the recovery service's time zone. */
public final class RecoveryClaim {
    private final String profileId;
    private final String challengeId;
    private final ZonedDateTime claimedAt;

    public RecoveryClaim(String profileId, String challengeId, ZonedDateTime claimedAt) {
        if (profileId.isBlank() || challengeId.isBlank()) {
            throw new IllegalArgumentException("Recovery requires an account and challenge ID.");
        }
        this.profileId = profileId;
        this.challengeId = challengeId;
        this.claimedAt = claimedAt;
    }

    public String getProfileId() { return profileId; }
    public String getChallengeId() { return challengeId; }
    public LocalDate getDate() { return claimedAt.toLocalDate(); }
    public Instant getTimestamp() { return claimedAt.toInstant(); }
}
