import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import {
  ApiError,
  addAddon,
  blockDates,
  buyBoost,
  buyHostPlan,
  deleteAddon,
  getHostView,
  hostAcceptBooking,
  hostCancelBooking,
  hostClaimDeposit,
  hostDeclineBooking,
  hostReplyReview,
  download,
  getHostInvoices,
  saveHostPhotos,
  signHostUpload,
  hostDeleteSpecialPrice,
  hostSaveSpecialPrice,
  hostSpecialPrices,
  setLeadOutcome,
  unblock,
  updateAddon,
  type Addon,
  type AddonUnit,
  type Booking,
  type HostView,
  type Lead,
  type ReviewView,
} from '../api'
import { Stars } from '../components/Stars'
import { InvoiceList, monthLabel, recentMonths } from '../components/Invoices'
import { PhotoManager } from '../components/PhotoManager'
import { Icon } from '../components/Icon'
import { SpecialPrices } from '../components/SpecialPrices'
import { useSite } from '../site'
import { inr, prettyDate, prettyDateTime, slotLabel, todayInIndia } from '../format'

type Tab = 'overview' | 'bookings' | 'enquiries' | 'reviews' | 'calendar' | 'photos' | 'addons' | 'plan'

const planName = { NONE: 'No plan', FOUNDING: 'Founding host (free)', MONTHLY: 'Monthly', YEARLY: 'Yearly' }

/** The host's dashboard. Opens for the person logged in with the farmhouse's host number (or the team). */
export function HostPage() {
  const { propertyId = '' } = useParams()
  const { pay, config, me, ready, ensureLogin } = useSite()
  const [view, setView] = useState<HostView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [tab, setTab] = useState<Tab>('overview')
  const loadSpecials = useCallback(() => hostSpecialPrices(propertyId), [propertyId])

  const load = useCallback(() => {
    if (!me) return
    getHostView(propertyId)
      .then((v) => {
        setView(v)
        setError(null)
      })
      .catch((e: ApiError) =>
        setError(
          e.status === 404
            ? `This farmhouse isn't listed with +${me.phone}. Log in with the mobile number on your listing, or call our team.`
            : e.message,
        ),
      )
  }, [propertyId, me])

  useEffect(load, [load])

  if (ready && !me) {
    return (
      <div className="container narrow host-login">
        <h1>Host login</h1>
        <p className="muted">Log in with the mobile number on your listing to open your dashboard.</p>
        <button type="button" className="btn btn-brand btn-lg" onClick={() => ensureLogin('Use the mobile number the team has on your listing.')}>
          Log in with mobile number
        </button>
      </div>
    )
  }

  if (error) return <div className="container staff"><p className="alert alert-error">{error}</p></div>
  if (!view) return <div className="container staff"><p className="muted">Loading…</p></div>

  const { property, summary, leads, blocks, plan, earnings, bookings, addons } = view
  const today = todayInIndia()
  const upcoming = bookings.filter((b) => b.status === 'CONFIRMED' && b.startDate >= today)
  const requests = bookings.filter((b) => b.status === 'REQUESTED')
  const daysLeft = plan.planUntil ? Math.round((Date.parse(plan.planUntil) - Date.parse(today)) / 864e5) : null

  async function outcome(lead: Lead, status: 'BOOKED' | 'NOT_BOOKED') {
    try {
      const res = await setLeadOutcome(propertyId, lead.id, status)
      setNotice(
        status === 'NOT_BOOKED'
          ? `Marked ${lead.reference} as not booked.`
          : res.datesBlocked
            ? `Marked ${lead.reference} as booked and blocked ${prettyDate(lead.eventDate)} on your calendar.`
            : `Marked ${lead.reference} as booked. Those dates were already blocked.`,
      )
      load()
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not save')
    }
  }

  async function checkout(start: () => Promise<{ paymentReference: string; amount: number; description: string }>, done: string) {
    try {
      if (await pay(await start())) {
        setNotice(done)
        load()
      }
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not start the payment')
    }
  }

  async function act(b: Booking, kind: BookingAction) {
    if (kind === 'cancel') return cancel(b)
    try {
      if (kind === 'accept') {
        await hostAcceptBooking(propertyId, b.reference)
        setNotice(`Accepted. We’ve asked ${b.guestName} to pay; the booking is confirmed once they do.`)
      } else if (kind === 'decline') {
        const reason = window.prompt(`Decline ${b.guestName}’s request? Tell them why (optional):`, 'Not available on these dates')
        if (reason === null) return
        await hostDeclineBooking(propertyId, b.reference, reason)
        setNotice(`Declined. We’ve told ${b.guestName}.`)
      } else {
        const amount = Number(window.prompt(`How much of the ${inr(b.deposit)} deposit do you claim for damage?`, String(b.deposit)))
        if (!amount) return
        const reason = window.prompt('What was damaged? Send photos to our team on WhatsApp too.')
        if (!reason) return
        await hostClaimDeposit(propertyId, b.reference, amount, reason)
        setNotice('Claim sent. Our team will check with the guest and decide within 3 working days.')
      }
      load()
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not save')
    }
  }

  async function cancel(b: Booking) {
    const reason = window.prompt(
      `Cancel ${b.reference} for ${b.guestName}? The guest gets a full refund and you get no payout. Tell them why:`,
    )
    if (reason === null) return
    try {
      await hostCancelBooking(propertyId, b.reference, reason)
      setNotice(`${b.reference} cancelled. The guest has been refunded in full.`)
      load()
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not cancel')
    }
  }

  const tabs: [Tab, string][] = [
    ['overview', 'Overview'],
    ['bookings', `Bookings${bookings.length ? ` (${bookings.length})` : ''}`],
    ['enquiries', `Enquiries${leads.length ? ` (${leads.length})` : ''}`],
    ['calendar', 'Calendar'],
    ['photos', 'Photos'],
    ['addons', 'Add-ons'],
    ['reviews', `Reviews${view.reviews.length ? ` (${view.reviews.length})` : ''}`],
    ['plan', 'Plan & boost'],
  ]

  return (
    <div className="container staff host">
      <div className="host-title">
        <div>
          <h1>{property.name}</h1>
          <p className="muted">
            {property.area} · keep this page private
            {view.status !== 'LIVE' && <span className="badge badge-warn"> Not visible to guests yet</span>}
            {view.status === 'LIVE' && !plan.listed && <span className="badge badge-warn"> Hidden: plan ended</span>}
            {plan.boostedUntil && <span className="badge"> Featured</span>}
          </p>
        </div>
        {view.status === 'LIVE' && plan.listed && (
          <Link to={`/farmhouse/${property.slug}`} className="btn btn-outline btn-sm" target="_blank">
            View listing
          </Link>
        )}
      </div>

      {daysLeft !== null && daysLeft <= 14 && (
        <p className={`alert ${plan.listed ? 'alert-warn' : 'alert-error'}`}>
          {plan.listed
            ? `Your plan ends in ${daysLeft} day${daysLeft === 1 ? '' : 's'} (${prettyDate(plan.planUntil!)}). Renew to stay visible.`
            : 'Your plan has ended, so guests can’t see your farmhouse. Renew to go live again.'}{' '}
          <button type="button" className="link-btn" onClick={() => setTab('plan')}>Renew</button>
        </p>
      )}
      {notice && <p className="alert alert-ok">{notice}</p>}

      <div className="tabs-scroll">
        <div className="segmented">
          {tabs.map(([id, label]) => (
            <button key={id} type="button" className={tab === id ? 'active' : ''} onClick={() => setTab(id)}>{label}</button>
          ))}
        </div>
      </div>

      {tab === 'overview' && (
        <>
          {requests.length > 0 && (
            <section className="panel panel-warn">
              <h2>Booking requests waiting for you ({requests.length})</h2>
              <p className="muted small">Reply within 24 hours, or the request closes by itself. The guest pays once you accept.</p>
              <BookingTable rows={requests} onAction={act} />
            </section>
          )}
          <div className="stats">
            <div><strong>{summary.lastThirtyDays}</strong><span>enquiries in the last 30 days</span></div>
            <div><strong>{earnings.upcoming}</strong><span>upcoming paid bookings</span></div>
            <div><strong>{inr(earnings.payoutPending)}</strong><span>payout due to you</span></div>
            <div><strong>{inr(earnings.paidOut)}</strong><span>paid out so far</span></div>
          </div>
          <section className="panel">
            <h2>Upcoming bookings</h2>
            {upcoming.length === 0 ? <p className="muted">No upcoming paid bookings.</p> : <BookingTable rows={upcoming} onAction={act} />}
          </section>
          <section className="panel">
            <h2>Latest enquiries</h2>
            {leads.length === 0 ? <p className="muted">No enquiries yet.</p> : <LeadTable rows={leads.slice(0, 5)} onOutcome={outcome} />}
          </section>
        </>
      )}

      {tab === 'bookings' && (
        <section className="panel">
          <h2>Bookings</h2>
          <p className="muted small">
            Guests paid on the site. You get the rent and add-ons, minus {plan.addonCommissionPercent}% of add-ons, after the stay.
          </p>
          {bookings.length === 0 ? <p className="muted">No paid bookings yet.</p> : <BookingTable rows={bookings} onAction={act} />}
        </section>
      )}

      {tab === 'enquiries' && (
        <section className="panel">
          <h2>Enquiries</h2>
          <p className="muted small">Did a guest book after contacting you? Tell us — it blocks the dates for you.</p>
          {leads.length === 0 ? <p className="muted">No enquiries yet.</p> : <LeadTable rows={leads} onOutcome={outcome} />}
        </section>
      )}

      {tab === 'calendar' && (
        <section className="panel">
          <h2>Block dates</h2>
          <p className="muted small">Booked offline or not available? Block the dates so guests don’t ask for them.</p>
          <BlockForm
            onSave={async (from, to, note) => {
              await blockDates(propertyId, from, to, note)
              setNotice(`Blocked ${prettyDate(from)}${from !== to ? ` to ${prettyDate(to)}` : ''}.`)
              load()
            }}
          />
          {blocks.length === 0 ? (
            <p className="muted">No dates blocked.</p>
          ) : (
            <ul className="list">
              {blocks.map((b) => (
                <li key={b.id}>
                  <span>
                    {prettyDate(b.fromDate)}
                    {b.fromDate !== b.toDate && ` – ${prettyDate(b.toDate)}`}
                    <span className="muted">
                      {' · '}
                      {b.source === 'PLATFORM_BOOKING' ? 'paid booking' : b.source === 'DIRECT_CONFIRMED' ? 'booked via enquiry' : b.note ?? 'blocked'}
                    </span>
                  </span>
                  {b.source !== 'PLATFORM_BOOKING' && (
                    <button type="button" className="btn btn-ghost" onClick={async () => { await unblock(propertyId, b.id); load() }}>
                      Unblock
                    </button>
                  )}
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      {tab === 'calendar' && (
        <section className="panel">
          <h2>Special-date prices</h2>
          <SpecialPrices
            dayUse={property.dayUsePriceMin != null}
            night={property.nightPriceMin != null}
            load={loadSpecials}
            save={(sp) => hostSaveSpecialPrice(propertyId, sp)}
            remove={(day) => hostDeleteSpecialPrice(propertyId, day)}
          />
        </section>
      )}

      {tab === 'addons' && (
        <section className="panel">
          <h2>Add-ons</h2>
          <p className="muted small">
            Extras guests can add when they book on the site. You arrange them; we keep {plan.addonCommissionPercent}% of what’s sold.
          </p>
          <AddonEditor
            addons={addons}
            onAdd={async (a) => { await addAddon(propertyId, a); load() }}
            onUpdate={async (id, a) => { await updateAddon(propertyId, id, a); load() }}
            onDelete={async (id) => { await deleteAddon(propertyId, id); load() }}
          />
        </section>
      )}

      {tab === 'reviews' && (
        <section className="panel">
          <h2>Reviews</h2>
          <p className="muted small">Guests who stayed can review within 30 days. You can reply once to each review; your reply is public.</p>
          {view.reviews.length === 0 ? (
            <p className="muted">No reviews yet. Guests get a reminder the day after their stay.</p>
          ) : (
            <ul className="review-list">
              {view.reviews.map((r) => (
                <HostReview key={r.bookingReference} r={r} propertyId={propertyId} onDone={(m) => { setNotice(m); load() }} />
              ))}
            </ul>
          )}
        </section>
      )}

      {tab === 'photos' && (
        <section className="panel">
          <h2>Photos</h2>
          <p className="muted small">Guests decide on photos. Add bright, wide shots; drag your best one to the front as the cover. Changes show on your listing right away.</p>
          <HostPhotos propertyId={propertyId} initial={property.photoUrls} uploadEnabled={config?.services.photoUpload ?? false} onSaved={(m) => { setNotice(m); load() }} />
        </section>
      )}

      {tab === 'plan' && (
        <>
          <section className="panel">
            <h2>Your plan</h2>
            <p>
              <strong>{planName[plan.plan]}</strong>
              {plan.planUntil && <span className="muted"> · {plan.listed ? 'until' : 'ended'} {prettyDate(plan.planUntil)}</span>}
            </p>
            <p className="muted small">Renewing adds time to the end of your current plan. Prices include GST.</p>
            <div className="plan-grid compact">
              <div className="plan">
                <h3>Monthly</h3>
                <p className="plan-price">{inr(plan.monthlyPrice)}<span> / month</span></p>
                <button type="button" className="btn btn-outline btn-block" onClick={() => checkout(() => buyHostPlan(propertyId, 'MONTHLY'), 'Plan extended by a month.')}>
                  Pay monthly
                </button>
              </div>
              <div className="plan plan-featured">
                <span className="badge">2 months free</span>
                <h3>Yearly</h3>
                <p className="plan-price">{inr(plan.yearlyPrice)}<span> / year</span></p>
                <button type="button" className="btn btn-brand btn-block" onClick={() => checkout(() => buyHostPlan(propertyId, 'YEARLY'), 'Plan extended by a year.')}>
                  Pay yearly
                </button>
              </div>
            </div>
          </section>
          <section className="panel">
            <h2>Boost</h2>
            <p className="muted small">Appear first in search with a Featured tag. {inr(plan.boostPerWeek)} a week.</p>
            {plan.boostedUntil && <p className="alert alert-ok">Boosted until {prettyDateTime(plan.boostedUntil)}.</p>}
            <div className="row wrap-row">
              {[1, 2, 4].map((w) => (
                <button
                  key={w}
                  type="button"
                  className="btn btn-outline"
                  disabled={!plan.listed}
                  onClick={() => checkout(() => buyBoost(propertyId, w), `Boosted for ${w} week${w === 1 ? '' : 's'}.`)}
                >
                  {w} week{w === 1 ? '' : 's'} · {inr(plan.boostPerWeek * w)}
                </button>
              ))}
            </div>
          </section>
          <section className="panel">
            <h2>Statements and invoices</h2>
            <p className="muted small">A monthly statement lists your stays, payouts and our charges. Download it for your accounts.</p>
            <Statements propertyId={propertyId} onError={setNotice} />
            <h3>Our invoices to you</h3>
            <InvoiceList
              load={() => getHostInvoices(propertyId)}
              pdfPath={(id) => `/api/host/${encodeURIComponent(propertyId)}/invoices/${id}.pdf`}
              empty="No invoices yet. You get one for each plan or boost you buy."
            />
          </section>
          {view.billing.length > 0 && (
            <section className="panel">
              <h2>Payments to us</h2>
              <ul className="list">
                {view.billing.map((x) => (
                  <li key={x.reference}>
                    <span>
                      {x.purpose === 'BOOST' ? `Boost, ${x.detail} week${x.detail === '1' ? '' : 's'}` : `${x.detail === 'YEARLY' ? 'Yearly' : 'Monthly'} plan`}
                      <span className="muted"> · {prettyDateTime(x.paidAt)} · {x.reference}</span>
                    </span>
                    <strong>{inr(x.amount)}</strong>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </>
      )}
    </div>
  )
}

type BookingAction = 'accept' | 'decline' | 'cancel' | 'claim'

function BookingTable({ rows, onAction }: { rows: Booking[]; onAction: (b: Booking, kind: BookingAction) => void }) {
  const today = todayInIndia()
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr><th>Booking</th><th>Guest</th><th>Stay</th><th>Your payout</th><th /></tr>
        </thead>
        <tbody>
          {rows.map((b) => (
            <tr key={b.reference}>
              <td className="mono">{b.reference}<div className="small"><StatusBadge b={b} /></div></td>
              <td>
                {b.guestName}
                {b.guestPhone && <div className="muted small"><a href={`tel:+${b.guestPhone}`}>+{b.guestPhone}</a></div>}
              </td>
              <td>
                {slotLabel[b.slotType]} · {b.guests} guests
                <div className="muted small">{prettyDate(b.startDate)}{b.slotType === 'NIGHT' ? ` – ${prettyDate(b.endDate)}` : ''}</div>
                {b.addons.length > 0 && <div className="muted small">+ {b.addons.map((a) => a.name).join(', ')}</div>}
                {b.guestNote && <div className="small note">“{b.guestNote}”</div>}
              </td>
              <td>
                <strong>{inr(b.payoutAmount)}</strong>
                <div className="muted small">{b.payoutStatus === 'PAID' ? 'paid' : b.payoutStatus === 'PENDING' ? 'after the stay' : b.status === 'REQUESTED' ? 'if accepted and paid' : '—'}</div>
                {b.deposit > 0 && b.depositStatus !== 'NONE' && (
                  <div className="muted small">deposit {b.depositStatus.toLowerCase()}{b.depositKept > 0 ? ` · ${inr(b.depositKept)}` : ''}</div>
                )}
              </td>
              <td>
                <div className="row">
                  {b.status === 'REQUESTED' && (
                    <>
                      <button type="button" className="btn btn-sm btn-brand" onClick={() => onAction(b, 'accept')}>Accept</button>
                      <button type="button" className="btn btn-sm btn-ghost" onClick={() => onAction(b, 'decline')}>Decline</button>
                    </>
                  )}
                  {b.status === 'CONFIRMED' && b.startDate > today && (
                    <button type="button" className="btn btn-sm btn-ghost" onClick={() => onAction(b, 'cancel')}>Cancel</button>
                  )}
                  {b.canClaimDeposit && (
                    <button type="button" className="btn btn-sm btn-outline" onClick={() => onAction(b, 'claim')}>Report damage</button>
                  )}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export function StatusBadge({ b }: { b: Booking }) {
  if (b.status === 'CANCELLED') return <span className="badge badge-muted">cancelled by {b.cancelledBy?.toLowerCase()}</span>
  if (b.status === 'PENDING_PAYMENT') return <span className="badge badge-warn">awaiting payment</span>
  if (b.status === 'REQUESTED') return <span className="badge badge-warn">request</span>
  if (b.status === 'DECLINED') return <span className="badge badge-muted">declined</span>
  return b.endDate <= todayInIndia() ? <span className="badge badge-muted">completed</span> : <span className="badge">confirmed</span>
}

function LeadTable({ rows, onOutcome }: { rows: Lead[]; onOutcome: (l: Lead, s: 'BOOKED' | 'NOT_BOOKED') => void }) {
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr><th>Ref</th><th>Guest</th><th>For</th><th>Received</th><th>Booked?</th></tr>
        </thead>
        <tbody>
          {rows.map((l) => (
            <tr key={l.id}>
              <td className="mono">{l.reference}</td>
              <td>{l.guestName}<div className="muted small">{l.guests} guests · {l.channel === 'WHATSAPP' ? 'WhatsApp' : 'Call'}</div></td>
              <td>{slotLabel[l.slotType]}<div className="muted small">{prettyDate(l.eventDate)}{l.nights > 1 ? ` · ${l.nights} nights` : ''}</div></td>
              <td className="small">{prettyDateTime(l.createdAt)}</td>
              <td>
                {l.status === 'NEW' ? (
                  <div className="row">
                    <button type="button" className="btn btn-sm btn-dark" onClick={() => onOutcome(l, 'BOOKED')}>Yes</button>
                    <button type="button" className="btn btn-sm btn-outline" onClick={() => onOutcome(l, 'NOT_BOOKED')}>No</button>
                  </div>
                ) : (
                  <span className={l.status === 'BOOKED' ? 'badge' : 'muted'}>{l.status === 'BOOKED' ? 'Booked' : 'Not booked'}</span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function AddonEditor({
  addons,
  onAdd,
  onUpdate,
  onDelete,
}: {
  addons: Addon[]
  onAdd: (a: Omit<Addon, 'id'>) => Promise<void>
  onUpdate: (id: string, a: Omit<Addon, 'id'>) => Promise<void>
  onDelete: (id: string) => Promise<void>
}) {
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [price, setPrice] = useState('')
  const [unit, setUnit] = useState<AddonUnit>('FLAT')
  const [error, setError] = useState<string | null>(null)

  async function add(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    try {
      await onAdd({ name, description, price: Number(price), unit })
      setName('')
      setDescription('')
      setPrice('')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not add')
    }
  }

  return (
    <>
      {addons.length > 0 && (
        <ul className="list addon-admin">
          {addons.map((a) => (
            <li key={a.id} className={a.active === false ? 'off' : ''}>
              <span>
                <strong>{a.name}</strong> · {inr(a.price)}{a.unit === 'PER_GUEST' ? ' per guest' : ''}
                {a.description && <span className="muted small"> · {a.description}</span>}
                {a.active === false && <span className="badge badge-muted">hidden</span>}
              </span>
              <span className="row">
                <button type="button" className="btn btn-sm btn-ghost" onClick={() => onUpdate(a.id, { ...a, active: a.active === false })}>
                  {a.active === false ? 'Show' : 'Hide'}
                </button>
                <button type="button" className="btn btn-sm btn-ghost" onClick={() => window.confirm(`Delete ${a.name}?`) && onDelete(a.id)}>
                  Delete
                </button>
              </span>
            </li>
          ))}
        </ul>
      )}
      <form className="inline-form" onSubmit={add}>
        <label>Name<input value={name} onChange={(e) => setName(e.target.value)} required maxLength={80} placeholder="e.g. DJ with sound" /></label>
        <label>Details<input value={description} onChange={(e) => setDescription(e.target.value)} maxLength={300} placeholder="What’s included" /></label>
        <label>Price ₹<input type="number" min={1} value={price} onChange={(e) => setPrice(e.target.value)} required /></label>
        <label>
          Charged
          <select value={unit} onChange={(e) => setUnit(e.target.value as AddonUnit)}>
            <option value="FLAT">Once per booking</option>
            <option value="PER_GUEST">Per guest</option>
          </select>
        </label>
        <button type="submit" className="btn btn-brand"><Icon name="plus" size={16} /> Add</button>
        {error && <p className="alert alert-error">{error}</p>}
      </form>
    </>
  )
}

function BlockForm({ onSave }: { onSave: (from: string, to: string, note?: string) => Promise<void> }) {
  const today = todayInIndia()
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [note, setNote] = useState('')
  const [error, setError] = useState<string | null>(null)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    try {
      await onSave(from, to || from, note || undefined)
      setFrom('')
      setTo('')
      setNote('')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not block')
    }
  }

  return (
    <form className="inline-form" onSubmit={submit}>
      <label>From<input type="date" required min={today} value={from} onChange={(e) => setFrom(e.target.value)} /></label>
      <label>To<input type="date" min={from || today} value={to} onChange={(e) => setTo(e.target.value)} /></label>
      <label>Note<input placeholder="e.g. family function" maxLength={200} value={note} onChange={(e) => setNote(e.target.value)} /></label>
      <button type="submit" className="btn btn-brand">Block</button>
      {error && <p className="alert alert-error">{error}</p>}
    </form>
  )
}

function HostReview({ r, propertyId, onDone }: { r: ReviewView; propertyId: string; onDone: (msg: string) => void }) {
  const [reply, setReply] = useState('')
  const [open, setOpen] = useState(false)
  return (
    <li>
      <div className="review-head">
        <span className="avatar">{r.guestName.slice(0, 1).toUpperCase()}</span>
        <div>
          <strong>{r.guestName}</strong>
          <div className="muted small">{prettyDate(r.stayedOn)} · {r.bookingReference}{r.hidden ? ' · hidden by our team' : ''}</div>
        </div>
      </div>
      <Stars value={r.rating} size={14} />
      {r.body && <p className="prewrap">{r.body}</p>}
      {r.hostReply ? (
        <div className="review-reply small"><strong>Your reply</strong><p className="prewrap">{r.hostReply}</p></div>
      ) : open ? (
        <form
          className="stack"
          onSubmit={async (e) => {
            e.preventDefault()
            try {
              await hostReplyReview(propertyId, r.bookingReference, reply)
              onDone('Reply posted.')
            } catch (err) {
              onDone(err instanceof Error ? err.message : 'Could not post the reply')
            }
          }}
        >
          <textarea rows={3} maxLength={1000} value={reply} onChange={(e) => setReply(e.target.value)} required placeholder="Thank the guest, or explain politely." />
          <button type="submit" className="btn btn-sm btn-brand">Post reply</button>
        </form>
      ) : (
        <button type="button" className="link-btn" onClick={() => setOpen(true)}>Reply</button>
      )}
    </li>
  )
}

function Statements({ propertyId, onError }: { propertyId: string; onError: (m: string) => void }) {
  const months = recentMonths()
  const [month, setMonth] = useState(months[0])
  return (
    <div className="row">
      <select value={month} onChange={(e) => setMonth(e.target.value)} aria-label="Month">
        {months.map((m) => <option key={m} value={m}>{monthLabel(m)}</option>)}
      </select>
      <button
        type="button"
        className="btn btn-outline btn-sm"
        onClick={() =>
          download(`/api/host/${encodeURIComponent(propertyId)}/statement.pdf?month=${month}`, `statement-${month}.pdf`).catch((e: Error) => onError(e.message))
        }
      >
        <Icon name="download" size={16} /> Download statement
      </button>
    </div>
  )
}

function HostPhotos({ propertyId, initial, uploadEnabled, onSaved }: { propertyId: string; initial: string[]; uploadEnabled: boolean; onSaved: (m: string) => void }) {
  const [urls, setUrls] = useState(initial)
  const [saving, setSaving] = useState(false)
  const changed = urls.join('|') !== initial.join('|')
  return (
    <>
      <PhotoManager urls={urls} onChange={setUrls} sign={() => signHostUpload(propertyId)} uploadEnabled={uploadEnabled} />
      <button
        type="button"
        className="btn btn-brand"
        disabled={!changed || saving || urls.length === 0}
        onClick={async () => {
          setSaving(true)
          try {
            await saveHostPhotos(propertyId, urls)
            onSaved('Photos saved.')
          } catch (e) {
            onSaved(e instanceof Error ? e.message : 'Could not save the photos')
          } finally {
            setSaving(false)
          }
        }}
      >
        {saving ? 'Saving…' : 'Save photos'}
      </button>
    </>
  )
}
