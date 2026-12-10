CREATE TRIGGER protect_balance BEFORE UPDATE OF chip_balance ON profiles
BEGIN
    SELECT RAISE(ABORT, 'statistics must not write balances');
END
