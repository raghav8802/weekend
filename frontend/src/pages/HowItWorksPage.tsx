import { Link } from 'react-router-dom'
import { Icon } from '../components/Icon'
import { useSite } from '../site'
import { inr } from '../format'
import { useTitle } from './InfoPages'

export function HowItWorksPage() {
  useTitle('How booking works')
  const { config } = useSite()
  const pr = config?.pricing
  return (
    <div className="container how">
      <h1>Two ways to book</h1>
      <p className="muted lead">Every farmhouse is visited and verified by our team. Then you choose how to book.</p>

      <div className="ways">
        <section className="way way-safe">
          <span className="trust-icon"><Icon name="lock" size={22} /></span>
          <h2>Book safely on the site</h2>
          <ol>
            <li>Pick the date, guests and add-ons like DJ or catering.</li>
            <li>Pay by UPI, card or net banking.</li>
            <li>Your dates are blocked at once and you get the host’s number.</li>
          </ol>
          <h3>What it costs</h3>
          <p>
            The host’s own price, plus a protection fee of {pr?.protectionFeePercent ?? 5}% of the rent (minimum{' '}
            {inr(pr?.protectionFeeMin ?? 299)}) and 18% GST on that fee. On a ₹20,000 booking that’s ₹1,000 + ₹180 GST.
          </p>
          <h3>What you get</h3>
          <ul className="ticks">
            <li><Icon name="check" size={16} /> Full refund if the host cancels</li>
            <li><Icon name="check" size={16} /> Full refund if the farmhouse isn’t as listed (tell us within 24 hours)</li>
            <li><Icon name="check" size={16} /> A clear cancellation policy</li>
            <li><Icon name="check" size={16} /> Our team on your side if something goes wrong</li>
          </ul>
        </section>

        <section className="way">
          <span className="trust-icon"><Icon name="chat" size={22} /></span>
          <h2>Contact the host directly</h2>
          <ol>
            <li>Log in with your mobile number.</li>
            <li>Tap WhatsApp or Call. Your message is ready with the date and group size.</li>
            <li>Agree the price and pay the host the way you both choose.</li>
          </ol>
          <h3>What it costs</h3>
          <p>
            Nothing for your first {pr?.freeContactsPerMonth ?? 10} farmhouses in any 30 days. Asking the same farmhouse again is
            free. After that, {inr(pr?.contactPackPrice ?? 99)} for {pr?.contactPackSize ?? 10} more contacts, or{' '}
            {inr(pr?.plannerPassPrice ?? 999)} for 30 days of unlimited contacts (for event planners).
          </p>
          <p className="alert alert-warn small">
            Direct deals are between you and the host and aren’t covered by our guarantee. Visit or video-call before paying any advance.
          </p>
        </section>
      </div>

      <section className="panel" id="cancellation">
        <h2>Cancellation policy for bookings paid on the site</h2>
        <div className="table-wrap">
          <table>
            <thead><tr><th>When you cancel</th><th>Rent</th><th>Add-ons</th><th>Protection fee</th></tr></thead>
            <tbody>
              <tr><td>7 or more days before</td><td>100% back</td><td>100% back</td><td>Kept</td></tr>
              <tr><td>3 to 6 days before</td><td>50% back</td><td>100% back</td><td>Kept</td></tr>
              <tr><td>Less than 3 days before</td><td>Not refunded</td><td>100% back</td><td>Kept</td></tr>
              <tr><td>The host cancels</td><td>100% back</td><td>100% back</td><td>100% back</td></tr>
              <tr><td>Farmhouse not as listed (claim within 24 h)</td><td>100% back</td><td>100% back</td><td>100% back</td></tr>
            </tbody>
          </table>
        </div>
        <p className="muted small">Refunds reach your original payment method in 5–7 working days.</p>
      </section>

      <section className="cta-band">
        <div>
          <h2>Own a farmhouse?</h2>
          <p className="muted">Zero commission on rent. First {pr?.foundingSlots ?? 50} farmhouses list free for a year.</p>
        </div>
        <Link to="/list-your-farmhouse" className="btn btn-dark btn-lg">List your farmhouse</Link>
      </section>
    </div>
  )
}
