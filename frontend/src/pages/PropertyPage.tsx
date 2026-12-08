import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  ApiError,
  buyContactPack,
  createLead,
  getAddons,
  getBlockedDates,
  getProperty,
  getQuote,
  getReviews,
  type Addon,
  type BookingSlot,
  type Channel,
  type LeadResponse,
  type PublicProperty,
  type PublicReview,
  type Quote,
  type SlotType,
} from '../api'
import { Stars } from '../components/Stars'
import { Icon, amenityIcon } from '../components/Icon'
import { Scenery } from '../components/Photos'
import { useSite } from '../site'
import { addDays, inr, photo, prettyDate, rentLines, slotLabel, todayInIndia } from '../format'
import { useTitle } from './InfoPages'

const CALENDAR_DAYS = 120

function weekdayWeekend(weekday: number, weekend: number | undefined, when: string) {
  if (weekend == null || weekend === weekday) return inr(weekday)
  return `${inr(weekday)} weekdays · ${inr(weekend)} ${when}`
}

export function PropertyPage() {
  const { slug = '' } = useParams()
  const [params] = useSearchParams()
  const [property, setProperty] = useState<PublicProperty | null>(null)
  useTitle(property ? `${property.name}, ${property.area}` : '')
  const [blocked, setBlocked] = useState<Set<string>>(new Set())
  const [addons, setAddons] = useState<Addon[]>([])
  const [loadError, setLoadError] = useState<string | null>(null)

  useEffect(() => {
    let current = true
    getProperty(slug)
      .then((p) => current && setProperty(p))
      .catch(
        (e: ApiError) =>
          current && setLoadError(e.status === 404 ? 'This farmhouse is not listed right now.' : e.message),
      )
    getAddons(slug)
      .then((a) => current && setAddons(a))
      .catch(() => current && setAddons([]))
    const today = todayInIndia()
    getBlockedDates(slug, today, addDays(today, CALENDAR_DAYS))
      .then((days) => current && setBlocked(new Set(days)))
      .catch(() => current && setBlocked(new Set()))
    return () => {
      current = false
    }
  }, [slug])

  if (loadError) {
    return (
      <div className="container empty">
        <h1>{loadError}</h1>
        <Link to="/" className="btn btn-dark">
          See all farmhouses
        </Link>
      </div>
    )
  }
  if (!property) {
    return (
      <div className="container listing">
        <div className="sk-line wide" />
        <div className="gallery skeleton-block" />
      </div>
    )
  }

  const p = property
  const photos = p.photoUrls.slice(0, 5)

  return (
    <div className="container listing">
      <Link to="/" className="back">
        <Icon name="left" size={16} /> All farmhouses
      </Link>
      <h1 className="listing-title">{p.name}</h1>
      <p className="listing-sub">
        <Icon name="pin" size={16} /> {p.area}, Delhi NCR
        {p.verified && (
          <>
            <span className="dot-sep">·</span>
            <span className="verified">
              <Icon name="shield" size={16} /> Verified by our team
            </span>
          </>
        )}
        {p.rating != null && (
          <>
            <span className="dot-sep">·</span>
            <a href="#reviews" className="stars-inline">★ {p.rating.toFixed(1)} · {p.reviewCount} review{p.reviewCount === 1 ? '' : 's'}</a>
          </>
        )}
        {p.demo && <span className="badge badge-muted">Sample listing</span>}
      </p>

      <div className={`gallery gallery-${Math.min(Math.max(photos.length, 1), 5)}`}>
        {photos.length === 0 ? (
          <Scenery seed={p.slug} />
        ) : (
          photos.map((url, i) => <img key={url} src={photo(url, i === 0 ? 1600 : 900)} alt={`${p.name} photo ${i + 1}`} className={`g${i}`} />)
        )}
      </div>

      <div className="listing-grid">
        <div className="listing-main">
          <div className="host-row">
            <div>
              <h2>Farmhouse in {p.area}</h2>
              <p className="muted">
                Up to {p.maxGuests} guests
                {p.bedrooms > 0 && ` · ${p.bedrooms} ${p.bedrooms === 1 ? 'room' : 'rooms'}`}
                {p.hasPool && ' · private pool'}
              </p>
            </div>
            <div className="avatar" aria-hidden="true">
              {p.hostFirstName.slice(0, 1).toUpperCase()}
            </div>
          </div>

          <ul className="highlights">
            <li>
              <Icon name="lock" size={24} />
              <div>
                <strong>Book with the guarantee</strong>
                <span className="muted">Pay here and get your money back if the farmhouse isn’t as listed or the host cancels.</span>
              </div>
            </li>
            <li>
              <Icon name="chat" size={24} />
              <div>
                <strong>Or talk to {p.hostFirstName} directly</strong>
                <span className="muted">WhatsApp or call the host. 10 free contacts every month.</span>
              </div>
            </li>
            {p.verified && (
              <li>
                <Icon name="shield" size={24} />
                <div>
                  <strong>Visited by our team</strong>
                  <span className="muted">We checked the property and the owner before listing it.</span>
                </div>
              </li>
            )}
            <li>
              <Icon name="percent" size={24} />
              <div>
                <strong>Zero commission on rent</strong>
                <span className="muted">You pay the host’s own price. We add nothing to the rent.</span>
              </div>
            </li>
          </ul>

          {p.description && (
            <section className="section">
              <h2>About this farmhouse</h2>
              <p className="prewrap">{p.description}</p>
            </section>
          )}

          {p.amenities.length > 0 && (
            <section className="section">
              <h2>What this place offers</h2>
              <ul className="amenities">
                {p.amenities.map((a) => (
                  <li key={a}>
                    <Icon name={amenityIcon(a)} size={24} />
                    {a}
                  </li>
                ))}
              </ul>
            </section>
          )}

          <section className="section">
            <h2>Prices</h2>
            <div className="price-table">
              {p.dayUsePriceMin != null && (
                <div>
                  <Icon name="sun" size={22} />
                  <span>Day-use</span>
                  <strong>{weekdayWeekend(p.dayUsePriceMin, p.dayUsePriceMax, 'Sat–Sun')}</strong>
                </div>
              )}
              {p.nightPriceMin != null && (
                <div>
                  <Icon name="moon" size={22} />
                  <span>Per night</span>
                  <strong>{weekdayWeekend(p.nightPriceMin, p.nightPriceMax, 'Fri–Sat nights')}</strong>
                </div>
              )}
            </div>
            <p className="muted small">
              {p.baseGuests != null && p.extraGuestPrice != null && (
                <>Prices include up to {p.baseGuests} guests; each extra guest is {inr(p.extraGuestPrice)} per {p.nightPriceMin != null && p.dayUsePriceMin == null ? 'night' : 'day or night'}. </>
              )}
              Festivals and New Year may have their own price. Pick a date to see the exact price.
              {p.securityDeposit != null && <> A refundable security deposit of {inr(p.securityDeposit)} is collected with the booking.</>}
            </p>
          </section>

          {addons.length > 0 && (
            <section className="section">
              <h2>Add-ons you can book</h2>
              <p className="muted small">Add these when you book on the site. Arranged by the host, paid with your booking.</p>
              <ul className="addon-list">
                {addons.map((a) => (
                  <li key={a.id}>
                    <Icon name={amenityIcon(a.name)} size={22} />
                    <div>
                      <strong>{a.name}</strong>
                      {a.description && <span className="muted small">{a.description}</span>}
                    </div>
                    <span className="addon-price">
                      {inr(a.price)}
                      <span className="muted small">{a.unit === 'PER_GUEST' ? ' / guest' : ''}</span>
                    </span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          <section className="section" id="cancellation">
            <h2>Cancellation policy</h2>
            <ul className="policy">
              <li><strong>7+ days before</strong><span>Rent and add-ons refunded in full</span></li>
              <li><strong>3–6 days before</strong><span>Half the rent back, add-ons in full</span></li>
              <li><strong>Under 3 days</strong><span>Add-ons refunded, rent is not</span></li>
              <li><strong>Host cancels</strong><span>Everything back, our fee included</span></li>
            </ul>
            <p className="muted small">
              For bookings paid on the site. The protection fee is kept when you cancel. <Link to="/how-it-works#cancellation">Details</Link>
            </p>
          </section>

          <Reviews slug={p.slug} rating={p.rating} count={p.reviewCount} />

          {p.houseRules && (
            <section className="section">
              <h2>House rules</h2>
              <p className="prewrap">{p.houseRules}</p>
            </section>
          )}

          <section className="section safety">
            <Icon name="info" size={22} />
            <p>
              Bookings agreed by calling or messaging the host are between you and the host, and are not covered by our
              guarantee. Visit or video-call the farmhouse before paying any advance.
            </p>
          </section>
        </div>

        <BookingCard
          property={p}
          blocked={blocked}
          initialDate={params.get('date') ?? ''}
          initialGuests={params.get('guests') ?? ''}
        />
      </div>

      <div className="mobile-bar">
        <div>
          <strong>{p.dayUsePriceMin != null ? inr(p.dayUsePriceMin) : p.nightPriceMin != null ? inr(p.nightPriceMin) : ''}</strong>
          <span className="muted"> {p.dayUsePriceMin != null ? 'day-use' : 'night'}</span>
          <div className="muted small">0% commission on rent</div>
        </div>
        <a href="#enquiry" className="btn btn-brand">
          Book or ask
        </a>
      </div>
    </div>
  )
}

function BookingCard({
  property,
  blocked,
  initialDate,
  initialGuests,
}: {
  property: PublicProperty
  blocked: Set<string>
  initialDate: string
  initialGuests: string
}) {
  const [mode, setMode] = useState<'book' | 'contact'>('book')
  return (
    <aside className="enquiry" id="enquiry">
      <div className="mode-tabs" role="tablist" aria-label="How to book">
        <button type="button" role="tab" aria-selected={mode === 'book'} className={mode === 'book' ? 'active' : ''} onClick={() => setMode('book')}>
          <Icon name="lock" size={16} /> Book safely
        </button>
        <button type="button" role="tab" aria-selected={mode === 'contact'} className={mode === 'contact' ? 'active' : ''} onClick={() => setMode('contact')}>
          <Icon name="chat" size={16} /> Contact host
        </button>
      </div>
      {mode === 'book' ? (
        <BookForm property={property} blocked={blocked} initialDate={initialDate} initialGuests={initialGuests} />
      ) : (
        <ContactForm property={property} blocked={blocked} initialDate={initialDate} initialGuests={initialGuests} />
      )}
    </aside>
  )
}

function useClash(date: string, days: number, blocked: Set<string>) {
  return useMemo(() => {
    if (!date) return null
    for (let i = 0; i < days; i++) {
      const d = addDays(date, i)
      if (blocked.has(d)) return d
    }
    return null
  }, [date, days, blocked])
}

interface FormProps {
  property: PublicProperty
  blocked: Set<string>
  initialDate: string
  initialGuests: string
}

function BookForm({ property, blocked, initialDate, initialGuests }: FormProps) {
  const navigate = useNavigate()
  const { config } = useSite()
  const slots: BookingSlot[] = []
  if (property.dayUsePriceMin != null) slots.push('DAY_USE')
  if (property.nightPriceMin != null) slots.push('NIGHT')
  const [slot, setSlot] = useState<BookingSlot>(slots[0])
  const [date, setDate] = useState(initialDate)
  const [nights, setNights] = useState(1)
  const [guests, setGuests] = useState(initialGuests)
  const [error, setError] = useState<string | null>(null)

  const units = slot === 'NIGHT' ? nights : 1
  const clash = useClash(date, units, blocked)
  const guestCount = Number(guests)
  const canQuote = Boolean(date) && guestCount > 0 && guestCount <= property.maxGuests && clash === null
  const [quote, setQuote] = useState<Quote | null>(null)
  const pr = config?.pricing
  const fromPrice = (slot === 'NIGHT' ? property.nightPriceMin : property.dayUsePriceMin) ?? 0

  // The server knows weekend and special-date prices, so the card always asks it for the real price.
  useEffect(() => {
    if (!canQuote) return
    let current = true
    const t = window.setTimeout(() => {
      getQuote(property.slug, { slotType: slot, startDate: date, nights: slot === 'NIGHT' ? nights : undefined, guests: guestCount })
        .then((q) => current && setQuote(q))
        .catch(() => current && setQuote(null))
    }, 250)
    return () => {
      current = false
      window.clearTimeout(t)
    }
  }, [canQuote, property.slug, slot, date, nights, guestCount])
  const shown = canQuote ? quote : null

  function next() {
    setError(null)
    if (!date || !guests) {
      setError('Choose a date and the number of guests.')
      return
    }
    if (Number(guests) > property.maxGuests) {
      setError(`This farmhouse allows up to ${property.maxGuests} guests.`)
      return
    }
    const q = new URLSearchParams({ slot, date, guests })
    if (slot === 'NIGHT') q.set('nights', String(nights))
    navigate(`/farmhouse/${property.slug}/book?${q}`)
  }

  return (
    <>
      <p className="enquiry-price">
        {shown ? (
          <>
            <strong>{inr(shown.rent)}</strong>{' '}
            <span className="muted">{slot === 'NIGHT' ? `for ${units} ${units === 1 ? 'night' : 'nights'}` : 'day-use'}</span>
          </>
        ) : (
          <>
            <span className="muted">from </span><strong>{inr(fromPrice)}</strong>{' '}
            <span className="muted">{slot === 'NIGHT' ? 'night' : 'day-use'}</span>
          </>
        )}
      </p>
      {slots.length > 1 && (
        <div className="segmented" role="radiogroup" aria-label="Type of booking">
          {slots.map((s) => (
            <button key={s} type="button" role="radio" aria-checked={slot === s} className={slot === s ? 'active' : ''} onClick={() => setSlot(s)}>
              {slotLabel[s]}
            </button>
          ))}
        </div>
      )}
      <div className="field-box">
        <div className="field-row">
          <label className="fb-field">
            <span>{slot === 'NIGHT' ? 'Check-in' : 'Date'}</span>
            <input type="date" min={todayInIndia()} value={date} onChange={(e) => setDate(e.target.value)} />
          </label>
          {slot === 'NIGHT' && (
            <label className="fb-field">
              <span>Nights</span>
              <select value={nights} onChange={(e) => setNights(Number(e.target.value))}>
                {[1, 2, 3, 4, 5, 6, 7].map((n) => (
                  <option key={n} value={n}>{n}</option>
                ))}
              </select>
            </label>
          )}
        </div>
        <label className="fb-field">
          <span>Guests · max {property.maxGuests}</span>
          <input type="number" min={1} max={property.maxGuests} placeholder="How many?" value={guests} onChange={(e) => setGuests(e.target.value)} />
        </label>
      </div>
      {clash && <p className="alert alert-warn">{prettyDate(clash)} is already booked. Try another date.</p>}
      {error && <p className="alert alert-error">{error}</p>}
      <button type="button" className="btn btn-brand btn-block btn-lg" disabled={clash !== null} onClick={next}>
        {property.instantBook ? 'Reserve' : 'Request to book'}
      </button>
      <p className="muted small center">
        {property.instantBook
          ? 'You won’t be charged yet. Add DJ, catering and more on the next step.'
          : 'The host confirms within 24 hours. You pay only once they accept.'}
      </p>
      {shown && pr && (
        <dl className="mini-bill">
          {rentLines(shown.days, slot === 'NIGHT').map((l) => (
            <div key={l.text}>
              <dt>{l.text}</dt>
              <dd>{inr(l.amount)}</dd>
            </div>
          ))}
          {shown.extraGuestCharge > 0 && (
            <div>
              <dt>{shown.extraGuests} extra guests</dt>
              <dd>{inr(shown.extraGuestCharge)}</dd>
            </div>
          )}
          <div>
            <dt>Protection fee + GST</dt>
            <dd>{inr(shown.fee + shown.feeGst)}</dd>
          </div>
          <div className="total">
            <dt>Total before add-ons</dt>
            <dd>{inr(shown.rent + shown.fee + shown.feeGst)}</dd>
          </div>
        </dl>
      )}
    </>
  )
}

function ContactForm({ property, blocked, initialDate, initialGuests }: FormProps) {
  const { me, ensureLogin, refreshMe, pay, config } = useSite()
  const [slot, setSlot] = useState<SlotType>(property.dayUsePriceMin != null ? 'DAY_USE' : 'NIGHT')
  const [date, setDate] = useState(initialDate)
  const [nights, setNights] = useState(1)
  const [guests, setGuests] = useState(initialGuests)
  const [name, setName] = useState('')
  const [sending, setSending] = useState<Channel | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [outOfContacts, setOutOfContacts] = useState(false)
  const [sent, setSent] = useState<LeadResponse | null>(null)

  const clash = useClash(date, slot === 'NIGHT' ? nights : 1, blocked)
  const left = me ? Math.max(0, me.contacts.freeLimit - me.contacts.freeUsed) + me.contacts.credits : null

  async function contact(channel: Channel) {
    setError(null)
    setOutOfContacts(false)
    const who = name.trim() || me?.name || ''
    if (!who || !date || !guests) {
      setError('Add your name, date and number of guests so the host can reply quickly.')
      return
    }
    const loggedIn = await ensureLogin(
      `Log in with your mobile number to contact the host. Your first ${config?.pricing.freeContactsPerMonth ?? 10} farmhouses every month are free.`,
    )
    if (!loggedIn) return
    setSending(channel)
    try {
      const res = await createLead(property.slug, {
        guestName: who,
        eventDate: date,
        nights: slot === 'NIGHT' ? nights : undefined,
        guests: Number(guests),
        slotType: slot,
        channel,
      })
      setSent(res)
      refreshMe()
      if (res.contactUrl) window.location.assign(res.contactUrl)
    } catch (e) {
      if (e instanceof ApiError && e.status === 402) setOutOfContacts(true)
      setError(e instanceof Error ? e.message : 'Something went wrong')
    } finally {
      setSending(null)
    }
  }

  async function buyPack() {
    try {
      const checkout = await buyContactPack()
      if (await pay(checkout)) {
        await refreshMe()
        setOutOfContacts(false)
        setError(null)
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not start the payment')
    }
  }

  return (
    <>
      <p className="muted small contact-intro">
        Agree the date and price directly with {property.hostFirstName}. Direct deals are not covered by the booking guarantee.
      </p>
      <div className="segmented" role="radiogroup" aria-label="Type of booking">
        {(['DAY_USE', 'NIGHT', 'EVENT'] as SlotType[]).map((s) => (
          <button key={s} type="button" role="radio" aria-checked={slot === s} className={slot === s ? 'active' : ''} onClick={() => setSlot(s)}>
            {slotLabel[s]}
          </button>
        ))}
      </div>
      <div className="field-box">
        <div className="field-row">
          <label className="fb-field">
            <span>{slot === 'NIGHT' ? 'Check-in' : 'Date'}</span>
            <input type="date" min={todayInIndia()} value={date} onChange={(e) => setDate(e.target.value)} />
          </label>
          {slot === 'NIGHT' && (
            <label className="fb-field">
              <span>Nights</span>
              <select value={nights} onChange={(e) => setNights(Number(e.target.value))}>
                {[1, 2, 3, 4, 5, 6, 7].map((n) => (
                  <option key={n} value={n}>{n}</option>
                ))}
              </select>
            </label>
          )}
        </div>
        <label className="fb-field">
          <span>Guests · max {property.maxGuests}</span>
          <input type="number" min={1} max={property.maxGuests} placeholder="How many?" value={guests} onChange={(e) => setGuests(e.target.value)} />
        </label>
        <label className="fb-field">
          <span>Your name</span>
          <input value={name} maxLength={100} placeholder={me?.name ?? 'So the host knows who’s asking'} onChange={(e) => setName(e.target.value)} autoComplete="given-name" />
        </label>
      </div>

      {clash && <p className="alert alert-warn">The host has marked {prettyDate(clash)} as booked. Try another date.</p>}
      {error && <p className="alert alert-error">{error}</p>}
      {outOfContacts && config && (
        <button type="button" className="btn btn-dark btn-block" onClick={buyPack}>
          Get {config.pricing.contactPackSize} more contacts for {inr(config.pricing.contactPackPrice)}
        </button>
      )}

      <button type="button" className="btn btn-brand btn-block btn-lg" disabled={sending !== null || clash !== null} onClick={() => contact('WHATSAPP')}>
        <Icon name="chat" size={18} />
        {sending === 'WHATSAPP' ? 'Opening WhatsApp…' : 'WhatsApp the host'}
      </button>
      <button type="button" className="btn btn-outline btn-block" disabled={sending !== null || clash !== null} onClick={() => contact('CALL')}>
        <Icon name="phone" size={18} />
        {sending === 'CALL' ? 'Connecting…' : 'Call the host'}
      </button>
      <p className="muted small center">
        {left === null
          ? `${config?.pricing.freeContactsPerMonth ?? 10} free contacts every month after a quick login.`
          : me?.contacts.passUntil
            ? 'Planner pass: unlimited contacts.'
            : `${left} contact${left === 1 ? '' : 's'} left · asking the same farmhouse again is free.`}
      </p>

      {sent && (
        <div className="alert alert-ok">
          {sent.demo ? (
            <>
              Enquiry <strong>{sent.reference}</strong> logged. This is a sample listing, so no chat opens. On a real
              listing, WhatsApp opens with your message ready to send.
            </>
          ) : (
            <>
              Enquiry <strong>{sent.reference}</strong> sent. Host’s number: <strong>+{sent.hostPhone}</strong>.{' '}
              {sent.contactUrl && <a href={sent.contactUrl}>Open again</a>}
            </>
          )}
        </div>
      )}
    </>
  )
}

/** Reviews from guests who booked and stayed. */
function Reviews({ slug, rating, count }: { slug: string; rating?: number; count: number }) {
  const [reviews, setReviews] = useState<PublicReview[]>([])
  const [page, setPage] = useState(0)
  const [more, setMore] = useState(false)

  useEffect(() => {
    if (count === 0) return
    getReviews(slug, page)
      .then((r) => {
        setReviews((old) => (page === 0 ? r : [...old, ...r]))
        setMore(r.length === 20)
      })
      .catch(() => setMore(false))
  }, [slug, page, count])

  if (count === 0 || rating == null) return null
  return (
    <section className="section" id="reviews">
      <h2 className="rating-summary">
        <Stars value={rating} /> {rating.toFixed(1)} · {count} review{count === 1 ? '' : 's'}
      </h2>
      <p className="muted small">Only guests who booked and stayed here can leave a review.</p>
      <ul className="review-list">
        {reviews.map((r, i) => (
          <li key={i}>
            <div className="review-head">
              <span className="avatar">{r.guestFirstName.slice(0, 1).toUpperCase()}</span>
              <div>
                <strong>{r.guestFirstName}</strong>
                <div className="muted small">{r.stayedIn}</div>
              </div>
            </div>
            <Stars value={r.rating} size={14} />
            {r.body && <p className="prewrap">{r.body}</p>}
            {r.hostReply && (
              <div className="review-reply small">
                <strong>Host’s reply</strong>
                <p className="prewrap">{r.hostReply}</p>
              </div>
            )}
          </li>
        ))}
      </ul>
      {more && (
        <button type="button" className="btn btn-outline" onClick={() => setPage((n) => n + 1)}>
          Show more reviews
        </button>
      )}
    </section>
  )
}
