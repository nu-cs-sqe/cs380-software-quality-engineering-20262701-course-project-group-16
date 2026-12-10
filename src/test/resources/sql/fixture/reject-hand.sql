CREATE TRIGGER reject_hand BEFORE INSERT ON settled_hands
BEGIN
    SELECT RAISE(ABORT, 'test save failure');
END
