-- Tax invoices for what we charge (booking protection fees, contact packs, passes, host plans, boosts).
-- Numbers run in one unbroken series per financial year (April to March), as GST rules require.

CREATE TABLE invoice_counters (
    financial_year VARCHAR(5) PRIMARY KEY, -- e.g. 26-27
    last_number    INT        NOT NULL
);

CREATE TABLE invoices (
    id          UUID PRIMARY KEY,
    number      VARCHAR(16)  NOT NULL UNIQUE,
    payment_id  UUID         NOT NULL UNIQUE REFERENCES payments (id),
    -- Who we billed: a guest or a host.
    guest_id    UUID REFERENCES guests (id) ON DELETE SET NULL,
    property_id UUID REFERENCES properties (id) ON DELETE SET NULL,
    buyer_name  VARCHAR(150) NOT NULL,
    buyer_phone VARCHAR(15),
    description VARCHAR(200) NOT NULL,
    sac_code    VARCHAR(8)   NOT NULL,
    taxable     INT          NOT NULL,
    gst         INT          NOT NULL,
    total       INT          NOT NULL,
    issued_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX invoices_issued_idx ON invoices (issued_at);
CREATE INDEX invoices_guest_idx ON invoices (guest_id, issued_at DESC);
CREATE INDEX invoices_property_idx ON invoices (property_id, issued_at DESC);
