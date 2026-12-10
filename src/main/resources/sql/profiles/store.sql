INSERT INTO profiles (id, display_name, salt, password_hash, completed_statistics, chip_balance)
VALUES (?, ?, ?, ?, ?, ?)
ON CONFLICT(id) DO UPDATE SET
    display_name=excluded.display_name,
    salt=excluded.salt,
    password_hash=excluded.password_hash,
    completed_statistics=excluded.completed_statistics,
    chip_balance=excluded.chip_balance
