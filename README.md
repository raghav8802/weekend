# Weekend: farmhouse marketplace (Delhi NCR)

Guests find verified farmhouses and either **book on the site** (payment through Razorpay, booking guarantee,
refund policy) or **contact the host directly** on WhatsApp or by phone. Hosts keep 100% of the rent. The platform
earns from host plans, boosts, contact packs, the planner pass, a 5% booking protection fee and 12% of add-ons.

| Part | Stack | Folder |
| --- | --- | --- |
| API | Spring Boot 3.5 (Java 21), Spring JDBC, Flyway | `backend/` |
| Database | PostgreSQL 16 (needs the `btree_gist` extension) | `backend/src/main/resources/db/migration` |
| Web app | React 19 + TypeScript + Vite, installable as an app (PWA) | `frontend/` |
| Deploy | One Docker image, Render Blueprint (live + staging) | `Dockerfile`, `render.yaml` |

The team guide (every page, rule and price) is the *Weekend — Website Guide* doc; the launch plan is the
*Weekend — Go-live plan* doc.

## What the site does

**Guests** (`/`, `/farmhouses-in/<area>`, `/farmhouse/<slug>`, `/account`)

- Log in with a mobile number and a 6-digit code sent by SMS. Sessions last 60 days in a secure cookie;
  *Log out on all devices* is on the Profile tab.
- Search 24 farmhouses a page; filter (pool, day-use, overnight, 50+, 100+) and sort (price, rating).
- Prices by date: weekday, weekend and special dates (Diwali, New Year…), plus per-guest charges above a base count.
- *Instant book* or *request to book* (host answers within 24 h; guest then has 48 h to pay).
- Pay in full, or 30% now and the rest 7 days before (stays 14+ days away). Optional refundable security deposit.
- Refunds: 7+ days before, everything except the fee; 3–6 days, half the rent and all add-ons; under 3 days, add-ons
  only. Host or team cancellations refund everything. Refunds go back through Razorpay automatically.
- Reviews only from real stays; receipts and GST invoices as PDFs.

**Hosts** (`/host`, log in with the listing's mobile number): requests to accept or decline, bookings, payouts,
enquiries, calendar, prices by date, add-ons, photos (upload from the phone), reviews and replies, deposit claims,
plan and boost, monthly statements and invoices.

**Team** (`/admin`, log in with a team mobile number): overview and revenue, farmhouses, bookings (refunds, payouts,
deposits), leads, guests, reviews, host sign-ups; search, *load more* and CSV downloads; the GST register.
Owners also see **Team** (add people as Owner, Manager or Support) and the **Activity log** (every change: who,
what, when, from which IP).

| Role | Can do |
| --- | --- |
| Owner | Everything, including the team list and the activity log |
| Manager | Listings, bookings, refunds, payouts, deposits |
| Support | See everything; answer host sign-ups and hide reviews. Can't change listings or money |

**Public pages**: Help (FAQ + WhatsApp/call support), Contact (with grievance officer), Terms, Privacy, Refund policy.
Each page's HTML carries its own title, description, preview image and structured data, so WhatsApp, Facebook and
Google show farmhouses properly; `sitemap.xml` and `robots.txt` are generated.

## Going live: checklist

Do these in order. Nothing here needs code changes.

1. **Domain.** Buy it (e.g. GoDaddy, Namecheap). In Render: `weekend` service → Settings → Custom domains → add
   `www.yourdomain.in` and the bare domain; copy the DNS records Render shows into your domain's DNS. HTTPS is
   automatic.
2. **Render plans.** Sync the Blueprint (Render → Blueprints → Sync). It moves the live site to the *Standard* plan
   with 2 servers and a paid database (daily backups), and adds the *staging* site and database. Before syncing,
   create a `staging` branch in GitHub (staging deploys from it).
3. **Live settings** (Render → `weekend` → Environment). The live site **will not start** without the first two:

   | Variable | Example | Notes |
   | --- | --- | --- |
   | `OWNER_PHONES` | `9810012345,9899912345` | Team owners. Log in at `/admin`; add everyone else on the Team tab |
   | `SITE_URL` | `https://www.yourdomain.in` | Must be https |
   | `COMPANY_NAME`, `COMPANY_ADDRESS`, `GSTIN` | | On invoices, Contact and legal pages |
   | `SUPPORT_PHONE`, `SUPPORT_EMAIL`, `GRIEVANCE_OFFICER` | | Help and Contact pages |
   | `TEAM_ALERT_PHONES` | | Who gets new-booking and refund alerts |

4. **MSG91** (login codes, WhatsApp messages, SMS backup) — see *MSG91 setup* below.
5. **Razorpay** (payments and refunds) — see *Razorpay setup* below.
6. **Cloudinary** (photo uploads): create an account, then set `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`,
   `CLOUDINARY_API_SECRET`.
7. **Bot check** (recommended): Cloudflare Turnstile → add the site → set `TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET`.
8. **Analytics**: Google Analytics 4 → create a web stream → set `GA_MEASUREMENT_ID` (`G-…`). Google Search
   Console → add the domain → submit `https://www.yourdomain.in/sitemap.xml`.
9. **Monitoring**: Sentry → create a project (Browser JavaScript; one Java project too if you like) → set
   `SENTRY_DSN`. Uptime: create a free monitor at UptimeRobot or Better Stack for
   `https://www.yourdomain.in/actuator/health` (every 1–5 minutes, alert by SMS/email).
10. **Check it**: log in at `/admin` with an owner number, add a farmhouse, mark it live, make a ₹1 test booking with
    your own card (then refund it from the Bookings tab).

When the app starts with `APP_ENV=production` it **refuses to start** if `DEMO_OTP` or `DEMO_PAYMENTS` is on,
`OWNER_PHONES` is empty or `SITE_URL` isn't https. A refused deploy leaves the previous version running. It logs an
error at start-up for each of MSG91, Razorpay and Cloudinary that isn't set up yet.

### MSG91 setup

1. Create an MSG91 account and complete **DLT registration** (required in India for SMS): register the company as a
   Principal Entity, a sender id (header, 6 letters) and templates.
2. **Login codes**: an OTP template like *"##OTP## is your Weekend login code. It expires in 10 minutes. Don't share
   it."* → set `MSG91_OTP_TEMPLATE_ID`, `MSG91_AUTH_KEY`, `MSG91_SMS_SENDER`.
3. **WhatsApp**: connect a WhatsApp Business number in MSG91 → set `MSG91_WHATSAPP_NUMBER` (and
   `MSG91_WHATSAPP_NAMESPACE` if MSG91 shows one). Create and get approved one **utility** template per message
   below, in English, named exactly as shown, with body variables `{{1}}`, `{{2}}`… in this order:

   | Template | Variables |
   | --- | --- |
   | `weekend_booking_confirmed_guest` | guest name, farmhouse, dates, reference, amount paid, link |
   | `weekend_booking_confirmed_host` | host name, farmhouse, dates, guest name, guests, payout, link |
   | `weekend_booking_team_alert` | reference, farmhouse, dates, amount |
   | `weekend_payment_failed_guest` | guest name, farmhouse, link to try again |
   | `weekend_booking_cancelled_guest` | guest name, reference, farmhouse, refund amount, reason |
   | `weekend_booking_cancelled_host` | host name, reference, farmhouse, dates, reason |
   | `weekend_stay_reminder_guest` | guest name, farmhouse, date, host name, host phone, link |
   | `weekend_stay_reminder_host` | host name, farmhouse, date, guest name, guest phone, guests |
   | `weekend_payout_sent_host` | host name, amount, reference |
   | `weekend_plan_ending_host` | host name, farmhouse, last day, link |
   | `weekend_new_enquiry_host` | host name, guest first name, date, guests, enquiry reference |
   | `weekend_booking_request_host` | host name, farmhouse, dates, guests, payout, accept by, link |
   | `weekend_booking_requested_guest` | guest name, farmhouse, dates, accept-by time |
   | `weekend_booking_approved_guest` | guest name, farmhouse, dates, amount to pay, pay-by time, link |
   | `weekend_booking_declined_guest` | guest name, farmhouse, dates, reason, link to search |
   | `weekend_deposit_claim_team` | host name, reference, farmhouse, amount claimed, reason |
   | `weekend_review_request_guest` | guest name, farmhouse, link to review |
   | `weekend_deposit_returned_guest` | guest name, amount, reference |
   | `weekend_balance_due_guest` | guest name, amount due, farmhouse, due date, link |

4. **SMS backup** (optional, used if WhatsApp fails): for any message, create a DLT-approved SMS flow in MSG91 with
   the same variables as `##var1##`, `##var2##`… and set `MSG91_FLOW_<TEMPLATE IN CAPITALS>`, e.g.
   `MSG91_FLOW_BOOKING_CONFIRMED_GUEST`.

Messages are queued and retried with backoff; one never goes out twice. Team and host numbers always get a real SMS
code, even on the staging site.

### Razorpay setup

1. Activate the Razorpay account (KYC). Payment methods: UPI, cards, net banking, wallets.
2. Settings → API keys → generate **live** keys → set `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET`.
3. Settings → Webhooks → add `https://www.yourdomain.in/api/payments/razorpay/webhook`, choose a secret
   (set it as `RAZORPAY_WEBHOOK_SECRET`) and tick `payment.captured`, `order.paid`, `payment.failed`,
   `refund.processed`, `refund.failed`.
4. On staging use Razorpay **test** keys if you want to try the real checkout there.

Payouts to hosts are manual: pay from the bank and click *Mark payout paid* on the Bookings tab (the host gets a
WhatsApp message). A payout can't be marked while a deposit is still undecided.

### Get the accounts checked

- **CA**: the invoice format (each invoice shows one "GST 18%" line with no CGST/SGST or IGST split; SAC 998599 for the platform fee and
  998365 for boosts), invoice numbering per financial year, and whether rent collected for hosts needs TCS
  (section 52) as an e-commerce operator.
- **Lawyer**: Terms, Privacy and Refund pages (they use the company settings above).

## Test site (staging)

`weekend-staging` deploys the `staging` branch with test switches on: login codes on screen (except team and host
numbers), and a test checkout. Merge a change into `staging`, check it there, then into the live branch.

## Run it locally

```bash
sudo -u postgres psql -c "CREATE USER weekend WITH PASSWORD 'weekend' SUPERUSER;" -c "CREATE DATABASE weekend OWNER weekend;" -c "CREATE DATABASE weekend_test OWNER weekend;"
```

```bash
cd backend && DEMO_OTP=true DEMO_PAYMENTS=true OWNER_PHONES=9800000001 ./gradlew bootRun
```

```bash
cd frontend && npm install && npm run dev
```

Open http://localhost:5173. Locally, team and host numbers have no SMS: to log in as the owner, get a code for
another number, or add `MSG91_*` test keys.

The app accepts `DATABASE_URL` (`postgres://user:pass@host:port/db`) or `DB_URL` + `DB_USER` + `DB_PASSWORD`.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `APP_ENV` | `local` | `production` turns on the start-up safety checks |
| `OWNER_PHONES` | | Mobiles that are always team owners |
| `SITE_URL` | `http://localhost:5173` | Used in messages, previews, the sitemap |
| `DEMO_OTP` / `DEMO_PAYMENTS` | `false` | Test switches (local and staging only) |
| `BRAND_NAME` | `Weekend` | |
| `LEADS_PER_HOUR` | `20` | Contact requests allowed per IP per hour |
| `FREE_CONTACTS` | `10` | Free host contacts per guest in any 30 days |
| `MSG91_*`, `RAZORPAY_*`, `CLOUDINARY_*`, `TURNSTILE_*` | | Outside services, see above |
| `GA_MEASUREMENT_ID`, `SENTRY_DSN`, `SENTRY_ENVIRONMENT` | | Analytics and error reports |
| `COMPANY_*`, `GSTIN`, `SUPPORT_*`, `GRIEVANCE_OFFICER`, `TEAM_ALERT_PHONES` | | Business details |
| `PORT` | `8080` | |

Prices and percentages live under `app.pricing` in `backend/src/main/resources/application.yml`.

## Security and scale

- Logins: one-time codes (hashed, 10-minute expiry, 5 tries), per-number, per-IP and site-wide limits, Turnstile after
  repeated requests. Sessions are hashed tokens in an httpOnly, SameSite cookie; changes also need an
  `X-Requested-With` header.
- Headers: Content-Security-Policy, HSTS, no framing, strict referrer policy. Phone numbers are masked in logs and
  error reports.
- Money: payments verified by Razorpay signatures; webhooks are idempotent; late payments after expiry are refunded
  automatically; refunds are queued and retried.
- Two servers behind Render's load balancer; timed jobs and the message queue are safe to run on both. A nightly
  clean-up removes expired sessions, old rate counters and old message logs.
- Load check (local, one server, 300 farmhouses, 100 visitors at once for 60 s): ~976 requests/s, 0 errors,
  95% under 274 ms. To test staging: `k6 run -e BASE=https://<staging-url> loadtest/k6-browse.js`
  (or `node loadtest/node-quick.mjs <url> 100 60`). Never load-test the live site.

## Development

- CI (GitHub Actions) runs the server tests against PostgreSQL, the website build, and the Docker build on every
  push. Dependabot opens weekly update PRs.
- Tests: `cd backend && ./gradlew test` (uses `weekend_test`, override with `TEST_DB_URL`);
  `cd frontend && npm run build`.
