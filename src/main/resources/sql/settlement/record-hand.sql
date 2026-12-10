INSERT INTO settled_hands (hand_id, session_id, settled_at, receipt)
VALUES (?, ?, ?, ?)
ON CONFLICT(hand_id) DO NOTHING
