// Help, contact and the legal pages. Company details come from the server settings (COMPANY_NAME etc.);
// until they are set, a bracketed placeholder shows where they go.
import { useEffect } from 'react'
import { Link } from 'react-router-dom'
import { Icon } from '../components/Icon'
import { useSite } from '../site'
import { inr } from '../format'

const UPDATED = '8 December 2026'

/** Sets the browser tab title for a page. */
export function useTitle(title: string) {
  const { config } = useSite()
  const brand = config?.brandName ?? 'Weekend'
  useEffect(() => {
    document.title = title ? `${title} · ${brand}` : `${brand} · Farmhouses in Delhi NCR`
  }, [title, brand])
}

function useBusiness() {
  const { config } = useSite()
  const b = config?.business
  const brand = config?.brandName ?? 'Weekend'
  return {
    brand,
    company: b?.companyName ?? '[Company name]',
    address: b?.companyAddress ?? '[Registered office address]',
    phone: b?.supportPhone,
    email: b?.supportEmail ?? '[support email]',
    grievance: b?.grievanceOfficer ?? '[Grievance officer name]',
    gstin: b?.gstin,
    site: b?.siteUrl ?? '',
    pricing: config?.pricing,
  }
}

/** "+91 98765 43210" to a wa.me link. */
function whatsappLink(phone: string, text: string) {
  return `https://wa.me/${phone.replace(/\D/g, '')}?text=${encodeURIComponent(text)}`
}

export function SupportButtons({ topic }: { topic?: string }) {
  const b = useBusiness()
  if (!b.phone) return <p className="muted">Email us at {b.email}.</p>
  return (
    <div className="row wrap">
      <a className="btn btn-brand" href={whatsappLink(b.phone, topic ? `Hi, I need help with ${topic}.` : 'Hi, I need help.')} target="_blank" rel="noreferrer">
        <Icon name="chat" size={16} /> WhatsApp us
      </a>
      <a className="btn btn-outline" href={`tel:${b.phone.replace(/[^\d+]/g, '')}`}>
        <Icon name="phone" size={16} /> Call {b.phone}
      </a>
      {b.email && <a className="btn btn-ghost" href={`mailto:${b.email}`}>Email</a>}
    </div>
  )
}

const faqs: { q: string; a: React.ReactNode }[] = [
  {
    q: 'Is the farmhouse real and as shown?',
    a: 'Our team visits every farmhouse and checks the owner before it goes live. If you book on the site and the place is not as listed, tell us within 24 hours of arriving and we refund you in full.',
  },
  {
    q: 'What is the difference between booking on the site and contacting the host?',
    a: 'Booking on the site gets you the guarantee, a clear refund policy and our support. Contacting the host is free for your first few farmhouses each month, but anything you agree and pay directly is between you and the host.',
  },
  {
    q: 'What does "request to book" mean?',
    a: 'Some hosts confirm each booking themselves. You send the request with no payment; the host has 24 hours to accept, then you have 48 hours to pay. Farmhouses marked "Instant book" confirm straight away.',
  },
  {
    q: 'Can I pay part now and the rest later?',
    a: 'For stays at least 14 days away you can pay 30% now and the rest 7 days before. If the rest is not paid in time, the booking is cancelled under the refund policy.',
  },
  {
    q: 'What is the security deposit?',
    a: 'Some farmhouses ask for a refundable deposit, paid with your booking. It comes back to you after the stay unless the host reports damage within 2 days; our team checks every claim before any money is kept.',
  },
  {
    q: 'When do I get my refund?',
    a: 'We start refunds straight away. They reach your original payment method in 5 to 7 working days, depending on your bank.',
  },
  {
    q: 'Where are my receipts and GST invoices?',
    a: 'Each booking’s receipt is on its booking page. Tax invoices for our fees are under Account → Profile.',
  },
  {
    q: 'I own a farmhouse. How do I list it?',
    a: (
      <>
        Fill in the <Link to="/list-your-farmhouse">listing form</Link>. We visit, take photos if you need them and put
        it live. You keep 100% of the rent.
      </>
    ),
  },
  {
    q: 'How do hosts log in?',
    a: (
      <>
        On the <Link to="/host">host login</Link> page, with the mobile number on the listing. If it has changed, ask
        our team to update it.
      </>
    ),
  },
]

export function HelpPage() {
  useTitle('Help and support')
  return (
    <div className="container narrow info-page">
      <h1>Help and support</h1>
      <p className="muted">Most questions are answered below. For anything else, our team is on WhatsApp 9 AM to 9 PM, every day.</p>
      <SupportButtons />
      <h2>Common questions</h2>
      <div className="faq">
        {faqs.map((f) => (
          <details key={f.q}>
            <summary>{f.q}</summary>
            <div className="muted">{f.a}</div>
          </details>
        ))}
      </div>
      <p className="muted small">
        Also see the <Link to="/refund-policy">refund policy</Link>, <Link to="/terms">terms</Link> and{' '}
        <Link to="/privacy">privacy policy</Link>.
      </p>
    </div>
  )
}

export function ContactPage() {
  useTitle('Contact us')
  const b = useBusiness()
  return (
    <div className="container narrow info-page">
      <h1>Contact us</h1>
      <SupportButtons />
      <h2>Company</h2>
      <p>
        {b.company}
        <br />
        {b.address}
        {b.gstin && <><br />GSTIN {b.gstin}</>}
      </p>
      <h2>Grievance officer</h2>
      <p>
        Under the Information Technology Rules, 2021 and the Consumer Protection (E-Commerce) Rules, 2020, complaints can
        be sent to our grievance officer, {b.grievance}, at {b.email}. We acknowledge every complaint within 48 hours and
        resolve it within 30 days.
      </p>
    </div>
  )
}

export function RefundPolicyPage() {
  useTitle('Cancellation and refund policy')
  const b = useBusiness()
  return (
    <div className="container narrow info-page">
      <h1>Cancellation and refund policy</h1>
      <p className="muted small">Last updated {UPDATED}</p>
      <p>This policy covers bookings paid on {b.brand}. Deals made directly with a host are between you and the host.</p>
      <div className="table-wrap">
        <table>
          <thead><tr><th>What happens</th><th>Rent</th><th>Add-ons</th><th>Booking protection fee</th></tr></thead>
          <tbody>
            <tr><td>You cancel 7 or more days before</td><td>100% back</td><td>100% back</td><td>Kept</td></tr>
            <tr><td>You cancel 3 to 6 days before</td><td>50% back</td><td>100% back</td><td>Kept</td></tr>
            <tr><td>You cancel less than 3 days before</td><td>Not refunded</td><td>100% back</td><td>Kept</td></tr>
            <tr><td>The host cancels or declines</td><td>100% back</td><td>100% back</td><td>100% back</td></tr>
            <tr><td>Farmhouse not as listed (tell us within 24 hours of arriving)</td><td>100% back</td><td>100% back</td><td>100% back</td></tr>
          </tbody>
        </table>
      </div>
      <h2>Part payments</h2>
      <p>
        If you paid 30% in advance, the refund is worked out on what you actually paid. If the balance is not paid by its
        due date (7 days before the stay), the booking is cancelled as if you had cancelled on that day.
      </p>
      <h2>Security deposits</h2>
      <p>
        A refundable deposit comes back in full after the stay unless the host reports damage within 2 days. Our team
        reviews each claim, may ask both sides for photos, and returns whatever is not needed for the damage.
      </p>
      <h2>Fees</h2>
      <p>
        The booking protection fee ({b.pricing?.protectionFeePercent ?? 5}% of the stay, at least {inr(b.pricing?.protectionFeeMin ?? 299)}, plus GST) pays for the
        guarantee and our support. It is refunded only when the cancellation is not your choice. Contact packs and planner
        passes are not refundable once used.
      </p>
      <h2>How refunds are paid</h2>
      <p>
        To the original payment method, started the same day. Banks usually take 5 to 7 working days. If a refund hasn’t
        arrived after 10 working days, <Link to="/contact">contact us</Link> with the booking reference.
      </p>
    </div>
  )
}

export function TermsPage() {
  useTitle('Terms of use')
  const b = useBusiness()
  return (
    <div className="container narrow info-page legal">
      <h1>Terms of use</h1>
      <p className="muted small">Last updated {UPDATED}</p>
      <p>
        {b.brand} ({b.site}) is run by {b.company}, {b.address} (“we”, “us”). By using the website or app you agree to
        these terms.
      </p>
      <h2>1. What we do</h2>
      <p>
        We list farmhouses in Delhi NCR that our team has visited, and we let guests contact hosts or book and pay on the
        site. The farmhouse is provided by its host. We are an intermediary between guests and hosts; for bookings paid on
        the site we also collect the payment, hold it, and pay the host.
      </p>
      <h2>2. Your account</h2>
      <p>
        You log in with your mobile number and a one-time code. Keep your phone secure; you are responsible for activity on
        your account. You must be 18 or older to book.
      </p>
      <h2>3. Bookings paid on the site</h2>
      <ul>
        <li>The price shown at checkout is the full price: rent, add-ons, the booking protection fee with GST, and any refundable deposit.</li>
        <li>A booking is confirmed once paid (and, for request-to-book farmhouses, accepted by the host).</li>
        <li>Cancellations and refunds follow the <Link to="/refund-policy">refund policy</Link>.</li>
        <li>Follow the farmhouse’s house rules, guest count and timings. Hosts can refuse entry to extra guests, and damage can be charged from the deposit after our review.</li>
      </ul>
      <h2>4. Contacting hosts directly</h2>
      <p>
        When you contact a host by WhatsApp or phone, any deal you make is between you and the host. It is not covered by
        our guarantee. Visit or video-call before paying an advance.
      </p>
      <h2>5. Hosts</h2>
      <p>
        Hosts must own or be authorised to let the farmhouse, keep listing details true, honour confirmed bookings and
        follow the law (including local permissions for events, music and alcohol). Plans and boosts are paid in advance
        and renew only when the host pays again. We may pause a listing that breaks these terms or gets repeated genuine
        complaints.
      </p>
      <h2>6. Payments and invoices</h2>
      <p>
        Payments are processed by Razorpay. We issue GST invoices for our own fees. Rent is collected on behalf of the host
        and paid out after the stay.
      </p>
      <h2>7. Reviews</h2>
      <p>
        Only guests who stayed through a booking on the site can review it. Reviews must be honest and must not contain
        personal details, hate or abuse; we may hide reviews that break this rule.
      </p>
      <h2>8. Acceptable use</h2>
      <p>
        Don’t scrape the site, collect host numbers in bulk, create fake accounts or bookings, or try to break or overload
        the service. We may limit or close accounts that do.
      </p>
      <h2>9. Liability</h2>
      <p>
        We check farmhouses before listing them, but the stay is provided by the host. To the extent the law allows, our
        liability for a booking is limited to the amount you paid us for it. Nothing here limits rights you have under the
        Consumer Protection Act, 2019.
      </p>
      <h2>10. Complaints and disputes</h2>
      <p>
        Contact our grievance officer ({b.grievance}, {b.email}). These terms are governed by Indian law; courts in New
        Delhi have jurisdiction.
      </p>
      <h2>11. Changes</h2>
      <p>We may update these terms; the date above shows the latest version. Bookings already confirmed keep the terms in force when they were made.</p>
    </div>
  )
}

export function PrivacyPage() {
  useTitle('Privacy policy')
  const b = useBusiness()
  return (
    <div className="container narrow info-page legal">
      <h1>Privacy policy</h1>
      <p className="muted small">Last updated {UPDATED}</p>
      <p>
        {b.company} (“we”) runs {b.brand}. This policy explains what personal data we collect, why, and your rights under
        the Digital Personal Data Protection Act, 2023.
      </p>
      <h2>What we collect</h2>
      <ul>
        <li><strong>Account:</strong> your mobile number and the name you give us.</li>
        <li><strong>Bookings and enquiries:</strong> dates, group size, notes to the host, payments, refunds and reviews.</li>
        <li><strong>Hosts:</strong> name, phone, farmhouse details, photos, and payout details you share with our team.</li>
        <li><strong>Technical:</strong> IP address and device information for security and fraud prevention; if analytics is on, anonymous usage statistics (Google Analytics).</li>
      </ul>
      <p>We do not receive or store your card or UPI details; Razorpay handles them.</p>
      <h2>Why we use it</h2>
      <ul>
        <li>To log you in, run bookings and payments, and send booking messages by SMS and WhatsApp.</li>
        <li>To share what is needed with the other side of a booking: the host gets your name, number and booking details; the guest gets the host’s number once the booking is confirmed.</li>
        <li>To issue invoices and meet tax and accounting law.</li>
        <li>To prevent fraud and abuse and keep the service secure.</li>
      </ul>
      <h2>Who we share it with</h2>
      <p>
        Service providers who work for us: Razorpay (payments), MSG91 (SMS and WhatsApp), Cloudinary (photos), our cloud
        host, and error and analytics tools. They may only use the data to provide their service. We don’t sell personal
        data. We share data with authorities when the law requires it.
      </p>
      <h2>How long we keep it</h2>
      <p>
        Account and booking data while your account is active and for 8 years after the last transaction, as tax law
        requires for invoices and payments. Login sessions expire after 60 days; old message logs are deleted after 180
        days.
      </p>
      <h2>Your rights</h2>
      <p>
        You can ask to see, correct or delete your data, or withdraw consent, by writing to {b.email}. We’ll reply within
        30 days. Some records (invoices, payments) must be kept by law. If you’re not satisfied, you can complain to our
        grievance officer ({b.grievance}) and then to the Data Protection Board of India.
      </p>
      <h2>Cookies</h2>
      <p>
        One essential cookie keeps you logged in. If analytics is on, Google Analytics sets cookies to count visits; it
        does not identify you to us.
      </p>
    </div>
  )
}
