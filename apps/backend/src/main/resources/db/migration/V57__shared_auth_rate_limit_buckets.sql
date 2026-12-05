-- V56 is already used by the facility booking migration; this control starts at V57.
-- Shared atomic auth throttling across all backend replicas.
-- One row per hashed client network address; old buckets are periodically pruned by the filter.
CREATE TABLE auth_rate_limit_buckets (
  bucket_key varchar(64) PRIMARY KEY,
  window_start timestamptz NOT NULL,
  request_count integer NOT NULL CHECK (request_count >= 1)
);
CREATE INDEX idx_auth_rate_limit_window ON auth_rate_limit_buckets(window_start);
