import { useCallback, useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { ApiError, cancelBooking, download, getBooking, retryBookingPayment, writeReview, type Booking } from '../api'
import { Stars } from '../components/Stars'
import { Icon } from '../components/Icon'
import { Scenery } from '../components/Photos'
import { useSite } from '../site'
import { inr, prettyDate, prettyDateTime, slotLabel, photo } from '../format'

const statusLabel: Record<Booking['status'], string> = {
  REQUESTED: 'Waiting for the host',
  DECLINED: 'Not accepted',
  PENDING_PAYMENT: 'Waiting for payment',
  CONFIRMED: 'Confirmed',
  CANCELLED: 'Cancelled',
}

/** One protected booking, for the guest who made it. */
export function BookingPage() {
  const { ref = '' } = useParams()
  const [params] = useSearchParams()
  const { me, ready, ensureLogin, pay } = useSite()
  const [booking, setBooking] = useState<Booking | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    getBooking(ref)
      .then(setBooking)
      .catch((e: ApiError) => setError(e.status === 404 ? 'We couldn’t find this booking in your account.' : e.message))
  }, [ref])

  useEffect(() => {
    if (me) load()
  }, [me, load])

  if (ready && !me) {
    return (
      <div className="container empty">
        <h1>Log in to see your booking</h1>
        <button type="button" className="btn btn-brand" onClick={() => ensureLogin()}>Log in</button>
      </div>
    )
  }
  if (error) return <div className="container staff"><p className="alert alert-error">{error}</p></div>
  if (!booking) return <div className="container staff"><p className="muted">Loading…</p></div>

  const b = booking
  const upcoming = b.status === 'CONFIRMED' && b.refundIfCancelledNow != null

  async function cancel() {
    if (!window.confirm(`Cancel ${b.reference}? You’ll get ${inr(b.refundIfCancelledNow ?? 0)} back.`)) return
    try {
      const res = await cancelBooking(b.reference)
      setBooking(res)
      setNotice(`Cancelled. ${inr(res.refundAmount)} will be back in your account in 5–7 working days.`)
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not cancel')
    }
  }

  async function withdraw() {
    if (!window.confirm(b.status === 'REQUESTED' ? 'Withdraw this request?' : 'Drop this booking? Nothing has been paid.')) return
    try {
      setBooking(await cancelBooking(b.reference))
      setNotice('Done. Nothing was charged.')
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not withdraw')
    }
  }

  async function retry() {
    try {
      const started = await retryBookingPayment(b.reference)
      if (!started.paymentReference) return
      const what = b.pendingPayment === 'balance' ? `Balance for ${b.propertyName}` : b.propertyName
      if (await pay({ paymentReference: started.paymentReference, amount: started.amount, description: what })) {
        load()
        setNotice(b.pendingPayment === 'balance' ? 'Balance paid. You’re all set.' : null)
      }
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not start the payment')
    }
  }

  return (
    <div className="container booking-page">
      <Link to="/account" className="back">
        <Icon name="left" size={16} /> Your trips
      </Link>
      {params.get('new') && b.status === 'CONFIRMED' && (
        <div className="success-hero">
          <span className="success-icon"><Icon name="check" size={28} /></span>
          <div>
            <h1>You’re booked!</h1>
            <p className="muted">Booking {b.reference} is confirmed. The dates are blocked for you and we are messaging {b.hostFirstName} the details. You will get a WhatsApp/SMS confirmation and a reminder the day before.</p>
          </div>
        </div>
      )}
      {params.get('new') && b.status === 'REQUESTED' && (
        <div className="success-hero">
          <span className="success-icon"><Icon name="chat" size={28} /></span>
          <div>
            <h1>Request sent</h1>
            <p className="muted">
              We’ve sent your request to {b.hostFirstName}. They have until {b.requestExpiresAt ? prettyDateTime(b.requestExpiresAt) : 'tomorrow'} to reply, and we’ll message you on WhatsApp either way. Nothing is charged until they accept.
            </p>
          </div>
        </div>
      )}
      {!(params.get('new') && (b.status === 'CONFIRMED' || b.status === 'REQUESTED')) && <h1>Booking {b.reference}</h1>}
      {notice && <p className="alert alert-ok">{notice}</p>}

      <div className="book-grid">
        <div className="book-main">
          <section className="panel trip-card">
            <div className="trip-photo">
              {b.photoUrl ? <img src={photo(b.photoUrl, 600)} alt="" /> : <Scenery seed={b.propertySlug} label={false} />}
            </div>
            <div>
              <span className={`badge ${b.status === 'CONFIRMED' ? '' : b.status === 'CANCELLED' ? 'badge-muted' : 'badge-warn'}`}>
                {statusLabel[b.status]}
              </span>
              <h2><Link to={`/farmhouse/${b.propertySlug}`}>{b.propertyName}</Link></h2>
              <p className="muted">{b.propertyArea} · {slotLabel[b.slotType]}</p>
              <dl className="facts">
                <div><dt>{b.slotType === 'NIGHT' ? 'Check-in' : 'Date'}</dt><dd>{prettyDate(b.startDate)}</dd></div>
                {b.slotType === 'NIGHT' && <div><dt>Check-out</dt><dd>{prettyDate(b.endDate)}</dd></div>}
                <div><dt>Guests</dt><dd>{b.guests}</dd></div>
                <div><dt>Name</dt><dd>{b.guestName}</dd></div>
              </dl>
            </div>
          </section>

          {b.status === 'CONFIRMED' && (
            <section className="panel">
              <h2>Your host</h2>
              <div className="host-line">
                <span className="avatar">{b.hostFirstName.slice(0, 1)}</span>
                <div>
                  <strong>{b.hostFirstName}</strong>
                  {b.hostPhone ? (
                    <span className="muted small">+{b.hostPhone}</span>
                  ) : (
                    <span className="muted small">{b.demo ? 'Sample listing: no real host to call.' : 'Number shown once confirmed.'}</span>
                  )}
                </div>
                {b.hostPhone && (
                  <div className="row">
                    <a className="btn btn-sm btn-outline" href={`tel:+${b.hostPhone}`}><Icon name="phone" size={16} /> Call</a>
                    <a className="btn btn-sm btn-brand" href={`https://wa.me/${b.hostPhone}?text=${encodeURIComponent(`Hi ${b.hostFirstName}, this is ${b.guestName} (booking ${b.reference}).`)}`}>
                      <Icon name="chat" size={16} /> WhatsApp
                    </a>
                  </div>
                )}
              </div>
            </section>
          )}

          {b.status === 'CANCELLED' && (
            <section className="panel">
              <h2>Cancellation</h2>
              <p>
                {b.cancelledBy === 'GUEST' ? 'You cancelled this booking.' : b.cancelledBy === 'HOST' ? 'The host cancelled this booking.' : b.cancelledBy === 'TEAM' ? 'Our team cancelled this booking after your claim.' : 'This booking was cancelled.'}
                {b.cancelReason && <span className="muted"> “{b.cancelReason}”</span>}
              </p>
              <p><strong>{inr(b.refundAmount)}</strong> refunded to your original payment method.</p>
            </section>
          )}

          {b.status === 'REQUESTED' && (
            <section className="panel">
              <h2>Waiting for {b.hostFirstName}</h2>
              <p className="muted">
                The host replies by {b.requestExpiresAt ? prettyDateTime(b.requestExpiresAt) : 'tomorrow'}. If they don’t, the request closes by itself and nothing is charged.
              </p>
              <button type="button" className="btn btn-outline" onClick={withdraw}>Withdraw request</button>
            </section>
          )}

          {b.status === 'DECLINED' && (
            <section className="panel">
              <h2>Not accepted</h2>
              <p>{b.cancelReason ?? 'The host couldn’t take this booking.'} Nothing was charged.</p>
              <Link to="/" className="btn btn-brand">Find another farmhouse</Link>
            </section>
          )}

          {b.status === 'PENDING_PAYMENT' && (
            <section className="panel">
              <h2>Finish paying</h2>
              <p className="muted">
                Your dates aren’t held until the payment goes through. Pay soon: if someone else pays for these dates first, they get them.
              </p>
              <div className="row">
                <button type="button" className="btn btn-brand" onClick={retry}>
                  Pay {inr(b.payPlan === 'PART' ? (b.total ?? 0) - b.balanceDue : b.total ?? 0)}
                </button>
                <button type="button" className="btn btn-ghost" onClick={withdraw}>Drop it</button>
              </div>
            </section>
          )}

          {b.pendingPayment === 'balance' && b.balanceDueOn && (
            <section className="panel panel-warn">
              <h2>Balance due by {prettyDate(b.balanceDueOn)}</h2>
              <p className="muted">
                Pay the rest of your booking{b.deposit > 0 ? ', including the refundable deposit,' : ''} by {prettyDate(b.balanceDueOn)}. If it isn’t paid in time, the booking is cancelled under the cancellation policy.
              </p>
              <button type="button" className="btn btn-brand" onClick={retry}>Pay {inr(b.balanceDue)}</button>
            </section>
          )}

          {b.deposit > 0 && b.status === 'CONFIRMED' && (
            <section className="panel">
              <h2>Security deposit</h2>
              <p className="muted">
                {b.depositStatus === 'NONE' && `${inr(b.deposit)}, paid with your balance.`}
                {b.depositStatus === 'HELD' && `We hold ${inr(b.deposit)} and return it 2 days after your stay, unless the host reports damage.`}
                {b.depositStatus === 'CLAIMED' && `The host reported damage (${b.depositClaim ?? 'details with our team'}). Our team will contact you before deciding.`}
                {b.depositStatus === 'RETURNED' && `${inr(b.deposit)} returned to your original payment method.`}
                {b.depositStatus === 'KEPT' && `${inr(b.depositKept)} passed to the host for damage; ${inr(b.deposit - b.depositKept)} returned to you.`}
              </p>
            </section>
          )}

          {upcoming && (
            <section className="panel">
              <h2>Need to cancel?</h2>
              <ul className="policy">
                <li><strong>Until {prettyDate(b.fullRefundUntil)}</strong><span>Rent and add-ons back in full</span></li>
                <li><strong>Until {prettyDate(b.halfRefundUntil)}</strong><span>Half the rent, add-ons in full</span></li>
                <li><strong>After that</strong><span>Add-ons only</span></li>
              </ul>
              <p>If you cancel today you get <strong>{inr(b.refundIfCancelledNow ?? 0)}</strong> back.</p>
              <button type="button" className="btn btn-outline" onClick={cancel}>Cancel booking</button>
            </section>
          )}

          {b.canReview && <ReviewForm b={b} onDone={(msg) => { setNotice(msg); load() }} />}
          {b.myRating != null && (
            <section className="panel">
              <h2>Your review</h2>
              <p><Stars value={b.myRating} /> Thanks for helping other guests choose.</p>
            </section>
          )}

          {b.status === 'CONFIRMED' && b.myRating == null && !b.canReview && (
            <section className="panel safety">
              <Icon name="shield" size={22} />
              <p>
                <strong>Booking guarantee.</strong> If the farmhouse isn’t as listed, or the host doesn’t let you in, tell us
                within 24 hours with photos and we refund you in full.
              </p>
            </section>
          )}
        </div>

        <aside className="bill">
          <h3>Payment</h3>
          <dl className="bill-lines">
            <div><dt>Rent</dt><dd>{inr(b.rent)}</dd></div>
            {b.addons.map((l) => (
              <div key={l.addonId}><dt>{l.name}{l.quantity > 1 ? ` × ${l.quantity}` : ''}</dt><dd>{inr(l.amount)}</dd></div>
            ))}
            {b.fee != null && <div><dt>Protection fee</dt><dd>{inr(b.fee)}</dd></div>}
            {b.feeGst != null && <div><dt>GST on fee</dt><dd>{inr(b.feeGst)}</dd></div>}
            {b.deposit > 0 && <div><dt>Security deposit (refundable)</dt><dd>{inr(b.deposit)}</dd></div>}
            <div className="total"><dt>Total</dt><dd>{inr(b.total ?? 0)}</dd></div>
            {b.amountPaid > 0 && <div><dt>Paid</dt><dd>{inr(b.amountPaid)}</dd></div>}
            {b.balanceDue > 0 && b.status === 'CONFIRMED' && <div className="due-now"><dt>Still to pay</dt><dd>{inr(b.balanceDue)}</dd></div>}
            {b.refundAmount > 0 && <div className="refund"><dt>Refunded</dt><dd>−{inr(b.refundAmount)}</dd></div>}
          </dl>
          <p className="muted small">Booked {prettyDateTime(b.createdAt)}</p>
          {b.amountPaid > 0 && (
            <button
              type="button"
              className="btn btn-outline btn-sm btn-block"
              onClick={() =>
                download(`/api/bookings/${encodeURIComponent(b.reference)}/receipt.pdf`, `receipt-${b.reference}.pdf`).catch((e: Error) =>
                  setNotice(e.message),
                )
              }
            >
              <Icon name="download" size={16} /> Receipt and GST invoice (PDF)
            </button>
          )}
        </aside>
      </div>
    </div>
  )
}

function ReviewForm({ b, onDone }: { b: Booking; onDone: (msg: string) => void }) {
  const [rating, setRating] = useState(0)
  const [body, setBody] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!rating) {
      setError('Choose 1 to 5 stars.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      await writeReview(b.reference, rating, body.trim())
      onDone('Thanks! Your review is live on the listing.')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save your review')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="panel stack" id="review" onSubmit={submit}>
      <h2>How was {b.propertyName}?</h2>
      <Stars value={rating} onChange={setRating} size={32} />
      <label className="field">
        <span>Tell other guests about it <span className="muted">(optional)</span></span>
        <textarea rows={4} maxLength={2000} value={body} onChange={(e) => setBody(e.target.value)} placeholder="The place, the host, the food, anything that stood out." />
      </label>
      {error && <p className="alert alert-error">{error}</p>}
      <button type="submit" className="btn btn-brand" disabled={busy}>{busy ? 'Saving…' : 'Post review'}</button>
      <p className="muted small">Your first name and the month you stayed are shown with it.</p>
    </form>
  )
}
