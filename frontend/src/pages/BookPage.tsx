import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  getAddons,
  getProperty,
  getQuote,
  retryBookingPayment,
  startBooking,
  type Addon,
  type BookingSlot,
  type PublicProperty,
  type Quote,
} from '../api'
import { Icon, amenityIcon } from '../components/Icon'
import { Scenery } from '../components/Photos'
import { useSite } from '../site'
import { inr, prettyDate, slotLabel, rentLines } from '../format'

/** Step 2 of a protected booking: choose add-ons, see the full bill, log in and pay. */
export function BookPage() {
  const { slug = '' } = useParams()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const { me, ensureLogin, pay } = useSite()

  const slot = (params.get('slot') as BookingSlot) || 'DAY_USE'
  const date = params.get('date') ?? ''
  const nights = Number(params.get('nights') ?? 1)
  const guests = Number(params.get('guests') ?? 1)

  const [property, setProperty] = useState<PublicProperty | null>(null)
  const [addons, setAddons] = useState<Addon[]>([])
  const [chosen, setChosen] = useState<Record<string, number>>({})
  const [quote, setQuote] = useState<Quote | null>(null)
  const [name, setName] = useState('')
  const [agree, setAgree] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [startedRef, setStartedRef] = useState<string | null>(null)

  useEffect(() => {
    getProperty(slug).then(setProperty).catch((e: Error) => setError(e.message))
    getAddons(slug).then(setAddons).catch(() => setAddons([]))
  }, [slug])

  useEffect(() => {
    let current = true
    const selected = Object.entries(chosen).map(([addonId, quantity]) => ({ addonId, quantity }))
    getQuote(slug, { slotType: slot, startDate: date, nights: slot === 'NIGHT' ? nights : undefined, guests, addons: selected })
      .then((q) => {
        if (!current) return
        setQuote(q)
        setError(q.available ? null : 'These dates were just booked. Go back and pick another date.')
      })
      .catch((e: Error) => current && setError(e.message))
    return () => {
      current = false
    }
  }, [slug, slot, date, nights, guests, chosen])

  function toggle(a: Addon) {
    setChosen((c) => {
      const next = { ...c }
      if (next[a.id]) delete next[a.id]
      else next[a.id] = a.unit === 'PER_GUEST' ? guests : 1
      return next
    })
  }

  async function payNow() {
    setError(null)
    const who = name.trim() || me?.name || ''
    if (!who) {
      setError('Add the name the booking should be under.')
      return
    }
    if (!agree) {
      setError('Please accept the cancellation policy and house rules.')
      return
    }
    if (!(await ensureLogin('Log in with your mobile number to book. We send your booking details here.'))) return
    setBusy(true)
    try {
      const selected = Object.entries(chosen).map(([addonId, quantity]) => ({ addonId, quantity }))
      const started = startedRef
        ? await retryBookingPayment(startedRef)
        : await startBooking(slug, who, {
            slotType: slot,
            startDate: date,
            nights: slot === 'NIGHT' ? nights : undefined,
            guests,
            addons: selected,
          })
      setStartedRef(started.reference)
      const paid = await pay({
        paymentReference: started.paymentReference,
        amount: started.amount,
        description: `${property?.name ?? 'Farmhouse'} · ${prettyDate(date)}`,
      })
      if (paid) navigate(`/bookings/${started.reference}?new=1`)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not start the booking')
    } finally {
      setBusy(false)
    }
  }

  if (!date) {
    return (
      <div className="container empty">
        <h1>Choose your date first</h1>
        <Link to={`/farmhouse/${slug}`} className="btn btn-dark">Back to the farmhouse</Link>
      </div>
    )
  }


  return (
    <div className="container book">
      <Link to={`/farmhouse/${slug}`} className="back">
        <Icon name="left" size={16} /> Back
      </Link>
      <h1>Confirm and pay</h1>
      <div className="book-grid">
        <div className="book-main">
          <section className="panel">
            <h2>Your booking</h2>
            <dl className="facts">
              <div><dt>Type</dt><dd>{slotLabel[slot]}</dd></div>
              <div><dt>{slot === 'NIGHT' ? 'Check-in' : 'Date'}</dt><dd>{prettyDate(date)}</dd></div>
              {slot === 'NIGHT' && <div><dt>Nights</dt><dd>{nights}</dd></div>}
              <div><dt>Guests</dt><dd>{guests}</dd></div>
            </dl>
            <Link to={`/farmhouse/${slug}?date=${date}&guests=${guests}`} className="link-btn">Change</Link>
          </section>

          {addons.length > 0 && (
            <section className="panel">
              <h2>Add-ons</h2>
              <p className="muted small">Arranged by the host and paid with your booking. Refunded in full if you cancel.</p>
              <ul className="addon-pick">
                {addons.map((a) => {
                  const on = chosen[a.id] != null
                  return (
                    <li key={a.id} className={on ? 'on' : ''}>
                      <label>
                        <input type="checkbox" checked={on} onChange={() => toggle(a)} />
                        <Icon name={amenityIcon(a.name)} size={22} />
                        <span className="addon-text">
                          <strong>{a.name}</strong>
                          {a.description && <span className="muted small">{a.description}</span>}
                        </span>
                        <span className="addon-price">
                          {inr(a.price)}
                          <span className="muted small">{a.unit === 'PER_GUEST' ? ' / guest' : ''}</span>
                        </span>
                      </label>
                      {on && a.unit === 'PER_GUEST' && (
                        <div className="qty">
                          <span className="muted small">Plates</span>
                          <input
                            type="number"
                            min={1}
                            max={guests}
                            value={chosen[a.id]}
                            onChange={(e) =>
                              setChosen((c) => ({ ...c, [a.id]: Math.max(1, Math.min(guests, Number(e.target.value) || 1)) }))
                            }
                          />
                        </div>
                      )}
                    </li>
                  )
                })}
              </ul>
            </section>
          )}

          <section className="panel">
            <h2>Guest details</h2>
            <label className="field">
              <span>Booking name</span>
              <input value={name} placeholder={me?.name ?? 'Full name'} maxLength={100} onChange={(e) => setName(e.target.value)} autoComplete="name" />
            </label>
            {me ? (
              <p className="muted small">Booking details go to +{me.phone}.</p>
            ) : (
              <p className="muted small">You’ll log in with your mobile number when you pay.</p>
            )}
          </section>

          <section className="panel">
            <h2>Cancellation policy</h2>
            {quote && (
              <ul className="policy">
                <li><strong>Until {prettyDate(quote.fullRefundUntil)}</strong><span>Rent and add-ons refunded in full</span></li>
                <li><strong>Until {prettyDate(quote.halfRefundUntil)}</strong><span>Half the rent back, add-ons in full</span></li>
                <li><strong>After that</strong><span>Add-ons refunded, rent is not</span></li>
                <li><strong>If the host cancels</strong><span>Everything back, fee included</span></li>
              </ul>
            )}
            <label className="check">
              <input type="checkbox" checked={agree} onChange={(e) => setAgree(e.target.checked)} />
              I accept the cancellation policy and the farmhouse’s house rules.
            </label>
          </section>
        </div>

        <aside className="bill">
          <div className="bill-head">
            <div className="bill-thumb">
              {property?.photoUrls[0] ? <img src={property.photoUrls[0]} alt="" /> : <Scenery seed={slug} label={false} />}
            </div>
            <div>
              <strong>{property?.name ?? '…'}</strong>
              <span className="muted small">{property?.area}</span>
            </div>
          </div>
          {quote ? (
            <dl className="bill-lines">
              {rentLines(quote.days, slot === 'NIGHT').map((l) => (
                <div key={l.text}><dt>{l.text}</dt><dd>{inr(l.amount)}</dd></div>
              ))}
              {quote.extraGuestCharge > 0 && (
                <div><dt>{quote.extraGuests} extra guests</dt><dd>{inr(quote.extraGuestCharge)}</dd></div>
              )}
              {quote.addons.map((l) => (
                <div key={l.addonId}>
                  <dt>{l.name}{l.quantity > 1 ? ` × ${l.quantity}` : ''}</dt>
                  <dd>{inr(l.amount)}</dd>
                </div>
              ))}
              <div>
                <dt>
                  Protection fee
                  <span className="muted small"> covers the guarantee</span>
                </dt>
                <dd>{inr(quote.fee)}</dd>
              </div>
              <div><dt>GST on fee (18%)</dt><dd>{inr(quote.feeGst)}</dd></div>
              <div className="total"><dt>Total</dt><dd>{inr(quote.total)}</dd></div>
            </dl>
          ) : (
            <p className="muted">Working out the price…</p>
          )}
          {error && <p className="alert alert-error">{error}</p>}
          <button type="button" className="btn btn-brand btn-block btn-lg" disabled={busy || !quote || !quote.available} onClick={payNow}>
            <Icon name="lock" size={18} /> {busy ? 'Starting…' : quote ? `Pay ${inr(quote.total)}` : 'Pay'}
          </button>
          <ul className="guarantee">
            <li><Icon name="shield" size={16} /> Money back if the farmhouse isn’t as listed</li>
            <li><Icon name="check" size={16} /> Host gets 100% of the rent</li>
            <li><Icon name="chat" size={16} /> Help from our team if anything goes wrong</li>
          </ul>
        </aside>
      </div>
    </div>
  )
}
