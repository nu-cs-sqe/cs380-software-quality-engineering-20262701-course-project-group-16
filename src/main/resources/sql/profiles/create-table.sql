CREATE TABLE profiles (
    id TEXT NOT NULL PRIMARY KEY,
    display_name TEXT NOT NULL,
    salt TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    completed_statistics TEXT NOT NULL,
    chip_balance INTEGER NOT NULL CHECK (chip_balance >= 0)
) STRICT
