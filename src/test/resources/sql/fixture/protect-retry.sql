CREATE TRIGGER protect_retry BEFORE UPDATE ON profiles
BEGIN
    SELECT RAISE(ABORT, 'a repeated hand must not write');
END
