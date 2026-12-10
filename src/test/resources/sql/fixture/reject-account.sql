CREATE TRIGGER reject_account BEFORE INSERT ON profiles
WHEN NEW.id = 'blocked'
BEGIN
    SELECT RAISE(ABORT, 'blocked');
END
