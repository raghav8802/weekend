-- Outbox of messages to guests, hosts and the team. A message is written in the same transaction as the
-- change it is about (booking confirmed, cancelled...), then a background job sends it and retries.
CREATE TABLE notifications (
    id              UUID PRIMARY KEY,
    message         VARCHAR(40)  NOT NULL,
    phone           VARCHAR(15)  NOT NULL,
    vars            TEXT[]       NOT NULL DEFAULT '{}',
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    channel         VARCHAR(10)  CHECK (channel IN ('WHATSAPP', 'SMS')),
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error      VARCHAR(500),
    -- The same event never sends twice, e.g. 'booking-confirmed:BK-ABC123:host'.
    dedupe_key      VARCHAR(120) NOT NULL UNIQUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at         TIMESTAMPTZ
);

CREATE INDEX notifications_due_idx ON notifications (next_attempt_at) WHERE status = 'PENDING';
