-- Date-based prices and listing options for launch.
-- day_use_price_min / night_price_min are now the WEEKDAY price, *_max the WEEKEND price
-- (Saturday and Sunday for day-use; Friday and Saturday nights). A missing weekend price means the weekday price.

-- Prices for particular dates (New Year's Eve, Holi, long weekends). They replace the weekday/weekend price.
CREATE TABLE special_prices (
    property_id   UUID        NOT NULL REFERENCES properties (id) ON DELETE CASCADE,
    day           DATE        NOT NULL,
    label         VARCHAR(60) NOT NULL DEFAULT '',
    day_use_price INT CHECK (day_use_price > 0),
    night_price   INT CHECK (night_price > 0),
    PRIMARY KEY (property_id, day),
    CONSTRAINT special_price_given CHECK (day_use_price IS NOT NULL OR night_price IS NOT NULL)
);

ALTER TABLE properties
    -- The price covers up to base_guests; each extra guest costs extra_guest_price per day or night.
    ADD COLUMN base_guests       INT CHECK (base_guests > 0),
    ADD COLUMN extra_guest_price INT CHECK (extra_guest_price > 0),
    -- FALSE: the host must accept each booking request within a few hours, or the guest is refunded.
    ADD COLUMN instant_book      BOOLEAN NOT NULL DEFAULT TRUE,
    -- Refundable deposit collected with the booking and returned after the stay unless damage is reported.
    ADD COLUMN security_deposit  INT CHECK (security_deposit > 0),
    ADD CONSTRAINT extra_guest_pair CHECK ((base_guests IS NULL) = (extra_guest_price IS NULL));
