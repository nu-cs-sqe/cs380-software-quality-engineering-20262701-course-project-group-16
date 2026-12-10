CREATE TRIGGER orphan_history AFTER INSERT ON chip_history
BEGIN
    DELETE
FROM profiles
WHERE id = NEW.profile_id;
END
