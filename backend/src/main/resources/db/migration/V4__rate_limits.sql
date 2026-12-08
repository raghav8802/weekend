-- Request counters shared by every server, in fixed time windows (e.g. one hour).
-- Used to limit login codes, enquiries and sign-up forms per phone number or network address.
CREATE TABLE rate_hits (
    key          VARCHAR(120) NOT NULL,
    window_start TIMESTAMPTZ  NOT NULL,
    hits         INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (key, window_start)
);

CREATE INDEX rate_hits_window_idx ON rate_hits (window_start);
