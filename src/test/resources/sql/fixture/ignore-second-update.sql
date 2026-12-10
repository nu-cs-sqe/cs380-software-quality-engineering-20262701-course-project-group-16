CREATE TRIGGER ignore_second BEFORE UPDATE OF completed_statistics ON profiles
WHEN OLD.id = 'second'
BEGIN
    SELECT RAISE(IGNORE);
END
