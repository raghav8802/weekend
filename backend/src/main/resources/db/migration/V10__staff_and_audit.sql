-- Team accounts: staff log in with their mobile number and a one-time code, like everyone else.
-- OWNER: everything, including the team list and the audit log. MANAGER: all day-to-day work, money included.
-- SUPPORT: can look at everything, answer host sign-ups and hide reviews, but can't move money or edit listings.

CREATE TABLE staff (
    phone      VARCHAR(15)  PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    role       VARCHAR(10)  NOT NULL CHECK (role IN ('OWNER', 'MANAGER', 'SUPPORT')),
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by VARCHAR(15)
);

-- Every change the team makes: who, what, when, from where, and whether it worked.
CREATE TABLE audit_log (
    id          BIGSERIAL    PRIMARY KEY,
    at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    staff_phone VARCHAR(15),
    staff_name  VARCHAR(100),
    action      VARCHAR(200) NOT NULL,
    status      INT          NOT NULL,
    detail      TEXT,
    ip          VARCHAR(64)
);
CREATE INDEX audit_log_at_idx ON audit_log (at DESC);

-- Hosts now log in with their mobile number; the old private links stop working.
ALTER TABLE properties ALTER COLUMN host_token DROP NOT NULL;
UPDATE properties SET host_token = NULL;

-- "Log out everywhere" and session clean-up need these.
CREATE INDEX IF NOT EXISTS sessions_guest_idx ON sessions (guest_id);
CREATE INDEX IF NOT EXISTS sessions_expiry_idx ON sessions (expires_at);
