import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  buyContactPack,
  buyPlannerPass,
  getMyBookings,
  getMyContacts,
  getMyHosting,
  getMyInvoices,
  renameMe,
  type Booking,
  type GuestContact,
  type Hosting,
} from '../api'
import { Icon } from '../components/Icon'
import { InvoiceList } from '../components/Invoices'
import { Scenery } from '../components/Photos'
import { useSite } from '../site'
import { inr, prettyDate, prettyDateTime, slotLabel, photo } from '../format'
import { useTitle } from './InfoPages'

type Tab = 'trips' | 'contacts' | 'profile'

/** The guest's own page: protected bookings, hosts they contacted, contact credits and profile. */
export function AccountPage() {
  useTitle('Your account')
  const { me, ready, ensureLogin, logout, logoutEverywhere, refreshMe, pay } = useSite()
  const navigate = useNavigate()
  const [tab, setTab] = useState<Tab>('trips')
  const [bookings, setBookings] = useState<Booking[] | null>(null)
  const [contacts, setContacts] = useState<GuestContact[] | null>(null)
  const [hosting, setHosting] = useState<Hosting[]>([])
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    getMyBookings().then(setBookings).catch(() => setBookings([]))
    getMyContacts().then(setContacts).catch(() => setContacts([]))
    getMyHosting().then(setHosting).catch(() => setHosting([]))
  }, [])

  useEffect(() => {
    if (me) load()
  }, [me, load])

  if (ready && !me) {
    return (
      <div className="container empty">
        <Icon name="ticket" size={32} />
        <h1>Your trips</h1>
        <p className="muted">Log in to see your bookings and the hosts you contacted.</p>
        <button type="button" className="btn btn-brand" onClick={() => ensureLogin()}>Log in or sign up</button>
      </div>
    )
  }
  if (!me) return <div className="container staff"><p className="muted">Loading…</p></div>

  const c = me.contacts
  const freeLeft = Math.max(0, c.freeLimit - c.freeUsed)

  async function buy(kind: 'pack' | 'pass') {
    try {
      const checkout = kind === 'pack' ? await buyContactPack() : await buyPlannerPass()
      if (await pay(checkout)) {
        await refreshMe()
        setNotice(kind === 'pack' ? `${c.packSize} contacts added.` : 'Planner pass active: unlimited contacts for 30 days.')
      }
    } catch (e) {
      setNotice(e instanceof Error ? e.message : 'Could not start the payment')
    }
  }

  const upcoming = (bookings ?? []).filter((b) => b.status !== 'CANCELLED' && b.endDate >= new Date().toISOString().slice(0, 10))
  const past = (bookings ?? []).filter((b) => !upcoming.includes(b))

  return (
    <div className="container account">
      <div className="account-head">
        <span className="avatar avatar-lg">{(me.name ?? '?').slice(0, 1).toUpperCase()}</span>
        <div>
          <h1>{me.name ? `Hi, ${me.name.split(' ')[0]}` : 'Your account'}</h1>
          <p className="muted">+{me.phone}</p>
        </div>
      </div>

      {hosting.length > 0 && (
        <div className="alert alert-info hosting-note">
          <Icon name="home" size={18} />
          <span>You host {hosting.length === 1 ? hosting[0].name : `${hosting.length} farmhouses`}.</span>
          {hosting.map((h) => (
            <Link key={h.id} className="btn btn-sm btn-dark" to={`/host/${h.id}`}>Open {hosting.length > 1 ? h.name : 'host dashboard'}</Link>
          ))}
        </div>
      )}

      <section className="credits">
        <div className="credit-card">
          <span className="muted small">Free contacts this month</span>
          <strong>{freeLeft} <span className="muted">of {c.freeLimit}</span></strong>
          <div className="meter"><span style={{ width: `${(c.freeUsed / c.freeLimit) * 100}%` }} /></div>
          <span className="muted small">
            {c.nextFreeOn ? `Next free contact on ${prettyDateTime(c.nextFreeOn)}` : 'Asking the same farmhouse again within 30 days is free.'}
          </span>
        </div>
        <div className="credit-card">
          <span className="muted small">Bought contacts</span>
          <strong>{c.credits}</strong>
          <span className="muted small">Never expire</span>
          <button type="button" className="btn btn-sm btn-outline" onClick={() => buy('pack')}>
            +{c.packSize} for {inr(c.packPrice)}
          </button>
        </div>
        <div className="credit-card">
          <span className="muted small">Planner pass</span>
          <strong>{c.passUntil ? 'Active' : 'Off'}</strong>
          <span className="muted small">{c.passUntil ? `Unlimited until ${prettyDateTime(c.passUntil)}` : 'Unlimited contacts for 30 days. For event planners.'}</span>
          <button type="button" className="btn btn-sm btn-outline" onClick={() => buy('pass')}>
            {c.passUntil ? 'Extend' : 'Get'} for {inr(c.passPrice)}
          </button>
        </div>
      </section>
      {notice && <p className="alert alert-ok">{notice}</p>}

      <div className="segmented tabs-row">
        <button type="button" className={tab === 'trips' ? 'active' : ''} onClick={() => setTab('trips')}>Bookings</button>
        <button type="button" className={tab === 'contacts' ? 'active' : ''} onClick={() => setTab('contacts')}>Hosts contacted</button>
        <button type="button" className={tab === 'profile' ? 'active' : ''} onClick={() => setTab('profile')}>Profile</button>
      </div>

      {tab === 'trips' && (
        <>
          {bookings === null && <p className="muted">Loading…</p>}
          {bookings?.length === 0 && (
            <div className="empty small-empty">
              <p className="muted">No bookings yet. Book on the site to get the money-back guarantee.</p>
              <Link to="/" className="btn btn-dark">Find a farmhouse</Link>
            </div>
          )}
          {upcoming.length > 0 && <h2 className="sub">Upcoming</h2>}
          <div className="trip-grid">{upcoming.map((b) => <TripCard key={b.reference} b={b} />)}</div>
          {past.length > 0 && <h2 className="sub">Past and cancelled</h2>}
          <div className="trip-grid">{past.map((b) => <TripCard key={b.reference} b={b} />)}</div>
        </>
      )}

      {tab === 'contacts' && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Farmhouse</th><th>For</th><th>Host</th><th>When</th></tr></thead>
            <tbody>
              {(contacts ?? []).map((l) => (
                <tr key={l.reference}>
                  <td><Link to={`/farmhouse/${l.propertySlug}`}>{l.propertyName}</Link><div className="muted small mono">{l.reference}</div></td>
                  <td>{slotLabel[l.slotType]}<div className="muted small">{prettyDate(l.eventDate)} · {l.guests} guests</div></td>
                  <td>
                    {l.hostFirstName}
                    <div className="small">{l.hostPhone ? <a href={`tel:+${l.hostPhone}`}>+{l.hostPhone}</a> : <span className="muted">sample listing</span>}</div>
                  </td>
                  <td className="small">{prettyDateTime(l.createdAt)}<div className="muted">{l.charge === 'FREE' ? 'free contact' : l.charge === 'REPEAT' ? 'repeat, free' : l.charge === 'PASS' ? 'planner pass' : 'bought contact'}</div></td>
                </tr>
              ))}
              {contacts?.length === 0 && <tr><td colSpan={4} className="muted">You haven’t contacted any host yet.</td></tr>}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'profile' && (
        <section className="panel profile">
          <ProfileForm name={me.name ?? ''} onSaved={refreshMe} />
          <div>
            <h2>Tax invoices</h2>
            <p className="muted small">For our fees: booking protection, contact packs and planner passes. Each booking’s receipt is on its booking page.</p>
            <InvoiceList load={getMyInvoices} pdfPath={(id) => `/api/me/invoices/${id}.pdf`} />
          </div>
          <div className="row-actions">
            <button type="button" className="btn btn-outline" onClick={async () => { await logout(); navigate('/') }}>
              <Icon name="logout" size={16} /> Log out
            </button>
            <button
              type="button"
              className="btn btn-ghost"
              onClick={async () => {
                if (!window.confirm('Log out on every phone and computer where you are logged in with this number?')) return
                await logoutEverywhere()
                navigate('/')
              }}
            >
              Log out on all devices
            </button>
          </div>
          {me.teamRole && <Link to="/admin" className="btn btn-dark">Open team pages</Link>}
        </section>
      )}
    </div>
  )
}

function TripCard({ b }: { b: Booking }) {
  return (
    <Link to={`/bookings/${b.reference}`} className="trip">
      <div className="trip-photo">{b.photoUrl ? <img src={photo(b.photoUrl, 600)} alt="" /> : <Scenery seed={b.propertySlug} label={false} />}</div>
      <div className="trip-body">
        <span className={`badge ${b.status === 'CONFIRMED' ? '' : b.status === 'CANCELLED' ? 'badge-muted' : 'badge-warn'}`}>
          {b.status === 'CONFIRMED' ? 'Confirmed' : b.status === 'CANCELLED' ? 'Cancelled' : 'Not paid'}
        </span>
        <strong>{b.propertyName}</strong>
        <span className="muted small">{prettyDate(b.startDate)}{b.slotType === 'NIGHT' ? ` – ${prettyDate(b.endDate)}` : ' · day-use'} · {b.guests} guests</span>
        <span className="small">{inr(b.total ?? 0)} · {b.reference}</span>
      </div>
    </Link>
  )
}

function ProfileForm({ name, onSaved }: { name: string; onSaved: () => Promise<void> }) {
  const [value, setValue] = useState(name)
  const [saved, setSaved] = useState(false)
  return (
    <form
      className="inline-form"
      onSubmit={async (e) => {
        e.preventDefault()
        await renameMe(value)
        await onSaved()
        setSaved(true)
      }}
    >
      <label>
        Your name
        <input value={value} onChange={(e) => { setValue(e.target.value); setSaved(false) }} maxLength={100} required />
      </label>
      <button type="submit" className="btn btn-dark">Save</button>
      {saved && <span className="muted small">Saved</span>}
    </form>
  )
}
