SELECT claimed_at, reward, balance
FROM recovery_claims
WHERE profile_id = ?
ORDER BY rowid DESC
