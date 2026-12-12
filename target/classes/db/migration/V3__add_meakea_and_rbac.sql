-- Add Meakea SSO linkage and frontend-aligned employee fields
ALTER TABLE employees
    ADD COLUMN IF NOT EXISTS meakea_user_id VARCHAR(128) UNIQUE,
    ADD COLUMN IF NOT EXISTS phone VARCHAR(50),
    ADD COLUMN IF NOT EXISTS hired_at TIMESTAMP NOT NULL DEFAULT NOW();

UPDATE employees
SET hired_at = created_at
WHERE hired_at IS NULL;
