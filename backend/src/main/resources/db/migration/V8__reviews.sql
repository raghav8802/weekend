-- Reviews: one per completed booking, written by the guest who stayed. Only real stays can be reviewed.

CREATE TABLE reviews (
    booking_id      UUID PRIMARY KEY REFERENCES bookings (id) ON DELETE CASCADE,
    property_id     UUID          NOT NULL REFERENCES properties (id) ON DELETE CASCADE,
    guest_id        UUID          NOT NULL REFERENCES guests (id),
    guest_name      VARCHAR(100)  NOT NULL,
    rating          SMALLINT      NOT NULL CHECK (rating BETWEEN 1 AND 5),
    body            VARCHAR(2000) NOT NULL DEFAULT '',
    host_reply      VARCHAR(1000),
    host_replied_at TIMESTAMPTZ,
    -- Hidden by the team (abuse, personal details). Hidden reviews don't count in the rating.
    hidden          BOOLEAN       NOT NULL DEFAULT FALSE,
    stayed_on       DATE          NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX reviews_property_idx ON reviews (property_id, created_at DESC) WHERE NOT hidden;

-- Kept on the listing so search can show stars without a join.
ALTER TABLE properties
    ADD COLUMN rating_count INT NOT NULL DEFAULT 0,
    ADD COLUMN rating_sum   INT NOT NULL DEFAULT 0;
