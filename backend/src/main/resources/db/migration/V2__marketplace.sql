-- Marketplace features: guest accounts with contact credits, protected bookings with add-ons,
-- host plans and boosts, payments, and host sign-up requests.
-- All money is stored in whole rupees.

-- ---------- Host plans, boosts, demo flag ----------

ALTER TABLE properties
    ADD COLUMN plan          VARCHAR(20) NOT NULL DEFAULT 'NONE'
                             CHECK (plan IN ('NONE', 'FOUNDING', 'MONTHLY', 'YEARLY')),
    -- Last day the listing is paid for (or free, for founding hosts). Hidden from guests after it.
    ADD COLUMN plan_until    DATE,
    -- Boosted listings are shown first, with a "Featured" tag, until this moment.
    ADD COLUMN boosted_until TIMESTAMPTZ,
    -- Sample listings created for demos. Their contact buttons never open a real WhatsApp chat.
    ADD COLUMN is_demo       BOOLEAN     NOT NULL DEFAULT FALSE;

-- The first 50 farmhouses list free for 12 months from the day they were added.
UPDATE properties SET plan = 'FOUNDING',
                      plan_until = ((created_at AT TIME ZONE 'Asia/Kolkata')::date + INTERVAL '1 year')::date
WHERE id IN (SELECT id FROM properties ORDER BY created_at LIMIT 50);

-- ---------- Guest accounts ----------

CREATE TABLE guests (
    id              UUID PRIMARY KEY,
    phone           VARCHAR(15)  NOT NULL UNIQUE,
    name            VARCHAR(100),
    -- Bought contacts (₹99 for 10). They never expire.
    contact_credits INT          NOT NULL DEFAULT 0 CHECK (contact_credits >= 0),
    -- Planner pass: unlimited contacts until this moment.
    unlimited_until TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- One pending login code per phone number. Only a hash of the code is kept.
CREATE TABLE otp_codes (
    phone      VARCHAR(15) PRIMARY KEY,
    code_hash  VARCHAR(64) NOT NULL,
    attempts   INT         NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Logged-in sessions. The browser holds the token; we keep only its hash.
CREATE TABLE sessions (
    token_hash VARCHAR(64) PRIMARY KEY,
    guest_id   UUID        NOT NULL REFERENCES guests (id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX sessions_guest_idx ON sessions (guest_id);

-- Which guest made the enquiry, and how it was paid for:
-- FREE (one of the 10 a month), REPEAT (same farmhouse again within 30 days), CREDIT (bought pack), PASS (planner pass).
ALTER TABLE leads
    ADD COLUMN guest_id UUID REFERENCES guests (id) ON DELETE SET NULL,
    ADD COLUMN charge   VARCHAR(10) CHECK (charge IN ('FREE', 'REPEAT', 'CREDIT', 'PASS'));

CREATE INDEX leads_guest_created_idx ON leads (guest_id, created_at DESC);

-- ---------- Add-ons (DJ, catering, decoration...) ----------

CREATE TABLE addons (
    id          UUID PRIMARY KEY,
    property_id UUID         NOT NULL REFERENCES properties (id) ON DELETE CASCADE,
    name        VARCHAR(80)  NOT NULL,
    description VARCHAR(300) NOT NULL DEFAULT '',
    price       INT          NOT NULL CHECK (price > 0),
    -- FLAT: one price for the booking. PER_GUEST: price times the number of guests (catering per plate).
    unit        VARCHAR(12)  NOT NULL CHECK (unit IN ('FLAT', 'PER_GUEST')),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX addons_property_idx ON addons (property_id);

-- ---------- Protected bookings ----------

CREATE TABLE bookings (
    id               UUID PRIMARY KEY,
    reference        VARCHAR(12)  NOT NULL UNIQUE,
    property_id      UUID         NOT NULL REFERENCES properties (id) ON DELETE CASCADE,
    guest_id         UUID         NOT NULL REFERENCES guests (id),
    guest_name       VARCHAR(100) NOT NULL,
    guest_phone      VARCHAR(15)  NOT NULL,
    slot_type        VARCHAR(20)  NOT NULL CHECK (slot_type IN ('DAY_USE', 'NIGHT')),
    start_date       DATE         NOT NULL,
    nights           INT          NOT NULL DEFAULT 1 CHECK (nights BETWEEN 1 AND 30),
    guests           INT          NOT NULL CHECK (guests > 0),
    -- The host's price, which goes to the host in full.
    rent             INT          NOT NULL CHECK (rent >= 0),
    addons_total     INT          NOT NULL DEFAULT 0,
    -- Protection fee charged to the guest, and the GST on it.
    fee              INT          NOT NULL DEFAULT 0,
    fee_gst          INT          NOT NULL DEFAULT 0,
    total            INT          NOT NULL,
    -- Our cut of the add-ons, taken from the host's payout.
    addon_commission INT          NOT NULL DEFAULT 0,
    status           VARCHAR(20)  NOT NULL DEFAULT 'PENDING_PAYMENT'
                     CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED')),
    cancelled_by     VARCHAR(10)  CHECK (cancelled_by IN ('GUEST', 'HOST', 'TEAM', 'SYSTEM')),
    cancel_reason    VARCHAR(300),
    refund_amount    INT          NOT NULL DEFAULT 0,
    payout_amount    INT          NOT NULL DEFAULT 0,
    payout_status    VARCHAR(10)  NOT NULL DEFAULT 'NONE' CHECK (payout_status IN ('NONE', 'PENDING', 'PAID')),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    confirmed_at     TIMESTAMPTZ,
    cancelled_at     TIMESTAMPTZ,
    payout_paid_at   TIMESTAMPTZ
);

CREATE INDEX bookings_property_idx ON bookings (property_id, start_date);
CREATE INDEX bookings_guest_idx ON bookings (guest_id, created_at DESC);

-- A copy of each add-on as it was when booked, so later price changes don't alter old bookings.
CREATE TABLE booking_addons (
    booking_id UUID        NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    addon_id   UUID        NOT NULL,
    name       VARCHAR(80) NOT NULL,
    unit       VARCHAR(12) NOT NULL,
    unit_price INT         NOT NULL,
    quantity   INT         NOT NULL CHECK (quantity > 0),
    amount     INT         NOT NULL,
    PRIMARY KEY (booking_id, addon_id)
);

-- Platform bookings also block the calendar; cancelling the booking frees the dates.
ALTER TABLE availability_blocks DROP CONSTRAINT availability_blocks_source_check;
ALTER TABLE availability_blocks
    ADD CONSTRAINT availability_blocks_source_check
        CHECK (source IN ('HOST_BLOCKED', 'DIRECT_CONFIRMED', 'PLATFORM_BOOKING')),
    ADD COLUMN booking_id UUID REFERENCES bookings (id) ON DELETE CASCADE;

-- ---------- Payments ----------

CREATE TABLE payments (
    id          UUID PRIMARY KEY,
    reference   VARCHAR(16) NOT NULL UNIQUE,
    purpose     VARCHAR(20) NOT NULL
                CHECK (purpose IN ('BOOKING', 'CONTACT_PACK', 'PLANNER_PASS', 'SUBSCRIPTION', 'BOOST')),
    -- What the payer is charged, including GST.
    amount      INT         NOT NULL CHECK (amount > 0),
    -- The GST inside amount that is owed on our own fees.
    gst         INT         NOT NULL DEFAULT 0,
    status      VARCHAR(20) NOT NULL DEFAULT 'CREATED'
                CHECK (status IN ('CREATED', 'PAID', 'FAILED', 'REFUNDED', 'PARTLY_REFUNDED')),
    refunded    INT         NOT NULL DEFAULT 0,
    -- DEMO until a real gateway (Razorpay) is connected.
    provider    VARCHAR(20) NOT NULL DEFAULT 'DEMO',
    guest_id    UUID REFERENCES guests (id) ON DELETE SET NULL,
    property_id UUID REFERENCES properties (id) ON DELETE SET NULL,
    booking_id  UUID REFERENCES bookings (id) ON DELETE SET NULL,
    -- e.g. MONTHLY / YEARLY for a plan, number of weeks for a boost.
    detail      VARCHAR(40),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    paid_at     TIMESTAMPTZ
);

CREATE INDEX payments_status_paid_idx ON payments (status, paid_at);

-- ---------- Hosts asking to be listed ----------

CREATE TABLE host_applications (
    id             UUID PRIMARY KEY,
    name           VARCHAR(120) NOT NULL,
    phone          VARCHAR(15)  NOT NULL,
    farmhouse_name VARCHAR(150) NOT NULL,
    area           VARCHAR(80)  NOT NULL,
    max_guests     INT,
    message        VARCHAR(1000),
    status         VARCHAR(12)  NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'CONTACTED', 'LISTED', 'REJECTED')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
