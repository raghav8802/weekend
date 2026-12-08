-- The team lists page through rows newest first, and the nightly clean-up removes old rate-limit rows.
CREATE INDEX IF NOT EXISTS bookings_created_idx ON bookings (created_at DESC);
CREATE INDEX IF NOT EXISTS leads_created_idx ON leads (created_at DESC);
CREATE INDEX IF NOT EXISTS guests_created_idx ON guests (created_at DESC);
CREATE INDEX IF NOT EXISTS properties_listed_idx ON properties (status, plan_until);
