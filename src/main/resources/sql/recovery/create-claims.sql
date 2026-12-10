CREATE TABLE recovery_claims (
    challenge_id TEXT NOT NULL PRIMARY KEY,
    profile_id TEXT NOT NULL REFERENCES profiles(id),
    local_date TEXT NOT NULL,
    claimed_at TEXT NOT NULL,
    reward INTEGER NOT NULL CHECK (reward > 0),
    balance INTEGER NOT NULL CHECK (balance >= reward)
) STRICT
