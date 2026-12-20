-- Timed and contest sessions are recorded for a review (design 06 §11). rules_accepted_at says since
-- when the user knows it. Sessions from before this version are not recorded: nobody asked them.
ALTER TABLE sessions ADD COLUMN recorded boolean GENERATED ALWAYS AS (rules_accepted_at IS NOT NULL) STORED;
