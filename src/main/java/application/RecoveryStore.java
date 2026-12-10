package application;

import java.io.IOException;

/** Atomically checks eligibility and records one successful recovery claim. */
public interface RecoveryStore {
    RecoveryOutcome grantRecovery(RecoveryClaim claim) throws IOException;
}
