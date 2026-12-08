-- Going live: remove the sample farmhouses and everything paid with the test checkout (no real money moved).
-- Real listings, guest accounts and the team list are kept.

CREATE TEMP TABLE gone_bookings AS
SELECT b.id FROM bookings b JOIN properties p ON p.id = b.property_id WHERE p.is_demo
UNION
SELECT booking_id FROM payments WHERE provider = 'DEMO' AND booking_id IS NOT NULL;

CREATE TEMP TABLE gone_payments AS
SELECT id FROM payments
WHERE provider = 'DEMO'
   OR booking_id IN (SELECT id FROM gone_bookings)
   OR property_id IN (SELECT id FROM properties WHERE is_demo);

DELETE FROM refunds WHERE payment_id IN (SELECT id FROM gone_payments);
DELETE FROM invoices WHERE payment_id IN (SELECT id FROM gone_payments);
DELETE FROM payments WHERE id IN (SELECT id FROM gone_payments);
DELETE FROM bookings WHERE id IN (SELECT id FROM gone_bookings);
DELETE FROM properties WHERE is_demo;

-- Messages that were never sent for samples, and counters that belonged to them.
DELETE FROM notifications WHERE status = 'SKIPPED';
DELETE FROM invoice_counters WHERE NOT EXISTS (SELECT 1 FROM invoices);

-- Plans and boosts paid with the test checkout are void: reset founding/paid plans that no real payment backs.
UPDATE properties SET boosted_until = NULL WHERE boosted_until IS NOT NULL
    AND NOT EXISTS (SELECT 1 FROM payments pm WHERE pm.property_id = properties.id AND pm.purpose = 'BOOST'
                    AND pm.status = 'PAID');

-- Guests' bought contact credits and planner passes from test payments.
UPDATE guests SET contact_credits = 0, unlimited_until = NULL
WHERE NOT EXISTS (SELECT 1 FROM payments pm WHERE pm.guest_id = guests.id
                  AND pm.purpose IN ('CONTACT_PACK', 'PLANNER_PASS') AND pm.status = 'PAID');

DROP TABLE gone_payments;
DROP TABLE gone_bookings;
