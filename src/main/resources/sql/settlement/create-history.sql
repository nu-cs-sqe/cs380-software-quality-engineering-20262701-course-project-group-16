CREATE TABLE chip_history (
    profile_id TEXT NOT NULL REFERENCES profiles(id),
    hand_id TEXT NOT NULL REFERENCES settled_hands(hand_id),
    event_type TEXT NOT NULL,
    chip_change INTEGER NOT NULL,
    balance INTEGER NOT NULL CHECK (balance >= 0),
    PRIMARY KEY (profile_id, hand_id)
) STRICT
