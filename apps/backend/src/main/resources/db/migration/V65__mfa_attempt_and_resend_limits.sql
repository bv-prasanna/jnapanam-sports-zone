-- Persist MFA brute-force counters and per-account resend cooldown across replicas.
ALTER TABLE privileged_mfa
  ADD COLUMN IF NOT EXISTS challenge_attempts integer NOT NULL DEFAULT 0
    CHECK (challenge_attempts >= 0 AND challenge_attempts <= 5);
ALTER TABLE privileged_mfa
  ADD COLUMN IF NOT EXISTS challenge_sent_at timestamptz;
