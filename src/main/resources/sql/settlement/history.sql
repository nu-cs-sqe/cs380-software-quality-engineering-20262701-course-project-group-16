SELECT h.hand_id, h.session_id, h.settled_at, c.event_type, c.chip_change, c.balance,
       SUM(c.chip_change) OVER (PARTITION BY h.session_id ORDER BY h.rowid) AS session_net
FROM chip_history c
JOIN settled_hands h ON c.hand_id = h.hand_id
WHERE c.profile_id = ?
ORDER BY h.rowid DESC
