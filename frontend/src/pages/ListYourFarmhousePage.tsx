import { useState } from 'react'
import { applyAsHost } from '../api'
import { Icon } from '../components/Icon'
import { useSite } from '../site'
import { inr } from '../format'
import { useTitle } from './InfoPages'

/** Pitch for farmhouse owners, the plans, and a short form the team follows up on. */
export function ListYourFarmhousePage() {
  useTitle('List your farmhouse')
  const { config } = useSite()
  const pr = config?.pricing
  const [sent, setSent] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const f = new FormData(e.currentTarget)
    setBusy(true)
    setError(null)
    try {
      await applyAsHost({
        name: String(f.get('name')),
        phone: String(f.get('phone')),
        farmhouseName: String(f.get('farmhouseName')),
        area: String(f.get('area')),
        maxGuests: f.get('maxGuests') ? Number(f.get('maxGuests')) : undefined,
        message: String(f.get('message') ?? '') || undefined,
      })
      setSent(true)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not send')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <section className="hero hero-host">
        <div className="container hero-split">
          <div>
            <span className="eyebrow">For farmhouse owners</span>
            <h1>Keep 100% of every booking</h1>
            <p className="hero-sub">
              Guests find you, call you or book with a guarantee. We never take a cut of your rent. You pay a flat plan
              instead, and the first {pr?.foundingSlots ?? 50} farmhouses list free for a year.
            </p>
            <a href="#apply" className="btn btn-brand btn-lg">List your farmhouse</a>
          </div>
          <ul className="hero-points">
            <li><Icon name="percent" size={22} /><span><strong>0% commission</strong> on rent, always</span></li>
            <li><Icon name="chat" size={22} /><span><strong>Direct enquiries</strong> on WhatsApp and calls</span></li>
            <li><Icon name="lock" size={22} /><span><strong>Paid bookings</strong> with payouts after each stay</span></li>
            <li><Icon name="calendar" size={22} /><span><strong>One calendar</strong> so you’re never double-booked</span></li>
          </ul>
        </div>
      </section>

      <section className="container steps-section">
        <h2>How listing works</h2>
        <ol className="steps">
          <li><strong>Tell us about your farmhouse</strong><span>Fill the form below. We call you within 2 working days.</span></li>
          <li><strong>We visit and verify</strong><span>Our team checks the property and the owner, and takes photos.</span></li>
          <li><strong>Go live</strong><span>You get your host dashboard to manage enquiries, bookings, dates and add-ons.</span></li>
          <li><strong>Get paid</strong><span>Direct deals are yours. Paid bookings reach your bank after the stay.</span></li>
        </ol>
      </section>

      <section className="container plans" id="plans">
        <h2>Plans</h2>
        <p className="muted">Prices include 18% GST.</p>
        <div className="plan-grid">
          <div className="plan plan-featured">
            <span className="badge">First {pr?.foundingSlots ?? 50} farmhouses</span>
            <h3>Founding host</h3>
            <p className="plan-price">₹0<span> for 12 months</span></p>
            <ul>
              <li><Icon name="check" size={16} /> Everything in the yearly plan</li>
              <li><Icon name="check" size={16} /> Founding badge and early feedback calls</li>
            </ul>
          </div>
          <div className="plan">
            <h3>Monthly</h3>
            <p className="plan-price">{pr ? inr(pr.planMonthly) : '…'}<span> / month</span></p>
            <ul>
              <li><Icon name="check" size={16} /> Verified listing with photos</li>
              <li><Icon name="check" size={16} /> Unlimited enquiries</li>
              <li><Icon name="check" size={16} /> Paid bookings and add-ons</li>
            </ul>
          </div>
          <div className="plan">
            <h3>Yearly</h3>
            <p className="plan-price">{pr ? inr(pr.planYearly) : '…'}<span> / year</span></p>
            <ul>
              <li><Icon name="check" size={16} /> Everything in monthly</li>
              <li><Icon name="check" size={16} /> 2 months free</li>
            </ul>
          </div>
        </div>
        <div className="extras">
          <div><Icon name="trend" size={22} /><span><strong>Boost</strong> · {pr ? inr(pr.boostPerWeek) : '…'} a week to appear first in search with a Featured tag.</span></div>
          <div><Icon name="music" size={22} /><span><strong>Add-ons</strong> · Offer DJ, catering and decoration. We keep {pr?.addonCommissionPercent ?? 12}% of add-ons sold on the site.</span></div>
        </div>
      </section>

      <section className="container narrow" id="apply">
        <div className="panel">
          <h2>List your farmhouse</h2>
          {sent ? (
            <p className="alert alert-ok">Thanks! Our team will call you within 2 working days to plan the visit.</p>
          ) : (
            <form className="stack" onSubmit={submit}>
              <div className="two">
                <label className="field"><span>Your name</span><input name="name" required maxLength={120} /></label>
                <label className="field"><span>Mobile number</span><input name="phone" required inputMode="tel" placeholder="98xxx xxxxx" /></label>
              </div>
              <div className="two">
                <label className="field"><span>Farmhouse name</span><input name="farmhouseName" required maxLength={150} /></label>
                <label className="field"><span>Area</span><input name="area" required maxLength={80} placeholder="e.g. Chhattarpur" /></label>
              </div>
              <label className="field"><span>How many guests can it host?</span><input name="maxGuests" type="number" min={1} max={5000} /></label>
              <label className="field"><span>Anything else? (optional)</span><textarea name="message" rows={3} maxLength={1000} /></label>
              {error && <p className="alert alert-error">{error}</p>}
              <button type="submit" className="btn btn-brand btn-lg" disabled={busy}>{busy ? 'Sending…' : 'Send'}</button>
            </form>
          )}
        </div>
      </section>
    </>
  )
}
