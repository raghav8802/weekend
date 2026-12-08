-- Razorpay: each payment gets a gateway order; refunds are queued and sent by a background job,
-- so a slow or failing gateway never blocks a cancellation.

ALTER TABLE payments
    ADD COLUMN gateway_order_id   VARCHAR(40) UNIQUE,
    ADD COLUMN gateway_payment_id VARCHAR(40);

CREATE TABLE refunds (
    id                UUID PRIMARY KEY,
    payment_id        UUID        NOT NULL REFERENCES payments (id),
    amount            INT         NOT NULL CHECK (amount > 0),
    status            VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                      CHECK (status IN ('PENDING', 'SENT', 'PROCESSED', 'FAILED')),
    gateway_refund_id VARCHAR(40),
    attempts          INT         NOT NULL DEFAULT 0,
    next_attempt_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_error        TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at      TIMESTAMPTZ
);
CREATE INDEX refunds_due ON refunds (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX refunds_payment ON refunds (payment_id);
