-- Copied from the stack profile when the session starts. Null in sandboxes from before batch 1C.
ALTER TABLE sandboxes ADD COLUMN visible_test_command text;
