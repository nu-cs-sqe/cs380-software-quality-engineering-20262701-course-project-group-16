CREATE TABLE settled_hands (
    hand_id TEXT NOT NULL PRIMARY KEY,
    session_id TEXT NOT NULL,
    settled_at TEXT NOT NULL,
    receipt TEXT NOT NULL
) STRICT
