INSERT INTO profiles (id, display_name, salt, password_hash, completed_statistics, chip_balance)
VALUES (?, ?, ?, ?, ?, ?)
ON CONFLICT(id) DO NOTHING
