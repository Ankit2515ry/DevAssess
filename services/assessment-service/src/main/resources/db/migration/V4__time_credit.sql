-- While the workspace of a session is moved away from a lost host, its clock stands still (design 02 §8.8).
ALTER TABLE sessions ADD COLUMN sandbox_lost_at timestamptz;
