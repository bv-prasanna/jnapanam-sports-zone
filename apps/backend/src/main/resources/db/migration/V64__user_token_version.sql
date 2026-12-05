-- Versioned user sessions support immediate access-token invalidation.
ALTER TABLE users
  ADD COLUMN token_version bigint NOT NULL DEFAULT 0;
