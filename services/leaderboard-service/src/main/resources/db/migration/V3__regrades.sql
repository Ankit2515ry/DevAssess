-- Set when a submission of a finished contest was graded again (design 04 §14). Then the final ranking
-- is calculated once more. A little later, because usually many submissions change at the same time.
ALTER TABLE contest_results ADD COLUMN recalculate_at timestamptz;
CREATE INDEX contest_results_recalculate ON contest_results (recalculate_at) WHERE recalculate_at IS NOT NULL;
