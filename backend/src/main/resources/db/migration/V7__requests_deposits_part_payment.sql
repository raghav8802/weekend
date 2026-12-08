-- Request-to-book, refundable security deposits and paying part now / the rest later.

ALTER TABLE bookings DROP CONSTRAINT IF EXISTS bookings_status_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_check
    CHECK (status IN ('REQUESTED', 'DECLINED', 'PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED'));

ALTER TABLE bookings
    -- Request-to-book: the host has until this moment to accept, and can see the guest's note.
    ADD COLUMN request_expires_at TIMESTAMPTZ,
    ADD COLUMN guest_note         VARCHAR(500),
    -- When the host accepted the request; the guest then has 48 hours to pay.
    ADD COLUMN approved_at        TIMESTAMPTZ,
    -- Refundable deposit, returned after the stay unless the host makes a claim the team upholds.
    ADD COLUMN deposit            INT         NOT NULL DEFAULT 0 CHECK (deposit >= 0),
    ADD COLUMN deposit_status     VARCHAR(10) NOT NULL DEFAULT 'NONE'
                                  CHECK (deposit_status IN ('NONE', 'HELD', 'CLAIMED', 'RETURNED', 'KEPT')),
    ADD COLUMN deposit_kept       INT         NOT NULL DEFAULT 0,
    ADD COLUMN deposit_claim      VARCHAR(500),
    -- FULL: everything at once. PART: an advance now, the balance (with the deposit) before the stay.
    ADD COLUMN pay_plan           VARCHAR(4)  NOT NULL DEFAULT 'FULL' CHECK (pay_plan IN ('FULL', 'PART')),
    ADD COLUMN advance_amount     INT         NOT NULL DEFAULT 0,
    ADD COLUMN balance_due_on     DATE,
    ADD COLUMN balance_paid_at    TIMESTAMPTZ,
    ADD COLUMN amount_paid        INT         NOT NULL DEFAULT 0;

-- Bookings made before this change were paid in full.
UPDATE bookings SET amount_paid = total WHERE status = 'CONFIRMED'
    OR (status = 'CANCELLED' AND confirmed_at IS NOT NULL);

CREATE INDEX bookings_requests_idx ON bookings (request_expires_at) WHERE status = 'REQUESTED';
CREATE INDEX bookings_balance_idx ON bookings (balance_due_on) WHERE status = 'CONFIRMED' AND balance_paid_at IS NULL;
CREATE INDEX bookings_deposit_idx ON bookings (start_date) WHERE deposit_status IN ('HELD', 'CLAIMED');
