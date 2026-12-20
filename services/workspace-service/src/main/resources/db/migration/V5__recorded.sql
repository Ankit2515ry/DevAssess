-- stream-gateway records the terminal commands of these sessions (design 06 §11, ADR-035).
ALTER TABLE sandboxes ADD COLUMN recorded boolean NOT NULL DEFAULT false;
