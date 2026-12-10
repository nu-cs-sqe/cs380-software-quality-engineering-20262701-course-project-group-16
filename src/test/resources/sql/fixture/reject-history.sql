CREATE TRIGGER reject_history BEFORE INSERT ON chip_history
WHEN EXISTS (SELECT 1
FROM chip_history
WHERE hand_id = NEW.hand_id)
BEGIN
    SELECT RAISE(ABORT, 'blocked');
END
