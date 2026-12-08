import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  ApiError,
  adminApplicationStatus,
  adminApplications,
  adminBookings,
  adminMe,
  adminCsvPath,
  ADMIN_PAGE,
  type ListQuery,
  adminStaff,
  adminSaveStaff,
  adminAudit,
  adminCreate,
  adminDeleteSpecialPrice,
  adminSaveSpecialPrice,
  adminSpecialPrices,
  adminGuests,
  adminLeads,
  adminList,
  adminPayoutPaid,
  signTeamUpload,
  download,
  adminReviews,
  adminHideReview,
  adminSettleDeposit,
  adminRefund,
  adminRevenue,
  adminRefundDone,
  adminSetPlan,
  adminSetStatus,
  adminUpdate,
  type AdminProperty,
  type Booking,
  type GuestSummary,
  type HostApplication,
  type Lead,
  type Plan,
  type PropertyForm,
  type Revenue,
  type ReviewView,
  type RefundIssue,
  type StaffMe,
  type StaffMember,
  type StaffRole,
  type AuditEntry,
} from '../api'
import { Icon } from '../components/Icon'
import { SpecialPrices } from '../components/SpecialPrices'
import { StatusBadge } from './HostPage'
import { monthLabel, recentMonths } from '../components/Invoices'
import { PhotoManager } from '../components/PhotoManager'
import { useSite } from '../site'
import { inr, prettyDate, prettyDateTime, slotLabel, todayInIndia } from '../format'

/** Team-only pages. Team members log in with their mobile number, like everyone else; the owner adds them. */
export function AdminPage() {
  const { me, ready, ensureLogin, logout } = useSite()
  const [staff, setStaff] = useState<StaffMe | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setStaff(null)
    setError(null)
    if (!me) return
    adminMe()
      .then(setStaff)
      .catch((e: unknown) =>
        setError(
          e instanceof ApiError && e.status === 401
            ? `+${me.phone} is not on the team. Ask an owner to add this number, or log in with your team number.`
            : e instanceof Error ? e.message : 'Could not open the team pages',
        ),
      )
  }, [me])

  if (!ready) return <div className="container staff"><p className="muted">Loading…</p></div>
  if (!me || error) {
    return (
      <div className="panel login">
        <h1>Team login</h1>
        <p className="muted">Log in with your team mobile number. The code always comes by SMS.</p>
        {error && <p className="alert alert-error">{error}</p>}
        {me ? (
          <button className="btn btn-outline" type="button" onClick={logout}>Log out and use another number</button>
        ) : (
          <button className="btn btn-brand" type="button" onClick={() => ensureLogin('Use your team mobile number.')}>
            Log in with mobile number
          </button>
        )}
      </div>
    )
  }
  if (!staff) return <div className="container staff"><p className="muted">Loading…</p></div>
  return <Dashboard staff={staff} onLogout={logout} />
}

type AdminTab = 'revenue' | 'farmhouses' | 'bookings' | 'leads' | 'guests' | 'reviews' | 'applications' | 'team' | 'audit'

const planLabel: Record<Plan, string> = { NONE: 'No plan', FOUNDING: 'Founding', MONTHLY: 'Monthly', YEARLY: 'Yearly' }

function Dashboard({ staff, onLogout }: { staff: StaffMe; onLogout: () => void }) {
  const [tab, setTab] = useState<AdminTab>('revenue')
  const [properties, setProperties] = useState<AdminProperty[]>([])
  const [leads, setLeads] = useState<Lead[]>([])
  const [bookings, setBookings] = useState<Booking[]>([])
  const [guests, setGuests] = useState<GuestSummary[]>([])
  const [apps, setApps] = useState<HostApplication[]>([])
  const [revenue, setRevenue] = useState<Revenue | null>(null)
  const [loaded, setLoaded] = useState(false)
  const [editing, setEditing] = useState<AdminProperty | 'new' | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [filters, setFilters] = useState<Record<'bookings' | 'leads' | 'guests', ListQuery>>({ bookings: {}, leads: {}, guests: {} })
  const [more, setMore] = useState({ bookings: false, leads: false, guests: false })

  const handle = useCallback(
    (e: unknown) => {
      if (e instanceof ApiError && e.status === 401) onLogout()
      else setMessage(e instanceof Error ? e.message : 'Something went wrong')
    },
    [onLogout],
  )

  const load = useCallback(() => {
    Promise.all([adminList(), adminLeads(filters.leads), adminBookings(filters.bookings), adminGuests(filters.guests), adminApplications(), adminRevenue()])
      .then(([p, l, b, g, a, r]) => {
        setProperties(p)
        setLeads(l)
        setBookings(b)
        setGuests(g)
        setMore({ leads: l.length === ADMIN_PAGE, bookings: b.length === ADMIN_PAGE, guests: g.length === ADMIN_PAGE })
        setApps(a)
        setRevenue(r)
        setLoaded(true)
      })
      .catch(handle)
  }, [handle, filters])

  useEffect(load, [load])

  async function loadMore(list: 'bookings' | 'leads' | 'guests') {
    try {
      if (list === 'bookings') {
        const rows = await adminBookings({ ...filters.bookings, before: bookings[bookings.length - 1]?.createdAt })
        setBookings((old) => [...old, ...rows])
        setMore((m) => ({ ...m, bookings: rows.length === ADMIN_PAGE }))
      } else if (list === 'leads') {
        const rows = await adminLeads({ ...filters.leads, before: leads[leads.length - 1]?.createdAt })
        setLeads((old) => [...old, ...rows])
        setMore((m) => ({ ...m, leads: rows.length === ADMIN_PAGE }))
      } else {
        const rows = await adminGuests({ ...filters.guests, before: guests[guests.length - 1]?.createdAt })
        setGuests((old) => [...old, ...rows])
        setMore((m) => ({ ...m, guests: rows.length === ADMIN_PAGE }))
      }
    } catch (e) {
      handle(e)
    }
  }

  function tools(list: 'bookings' | 'leads' | 'guests', placeholder: string, statuses?: string[]) {
    return (
      <ListTools
        key={list}
        query={filters[list]}
        placeholder={placeholder}
        statuses={statuses}
        onSearch={(q) => setFilters((f) => ({ ...f, [list]: q }))}
        onCsv={() => download(adminCsvPath(list, filters[list]), `${list}.csv`).catch(handle)}
      />
    )
  }

  function moreButton(list: 'bookings' | 'leads' | 'guests') {
    return more[list] ? (
      <button type="button" className="btn btn-outline load-more" onClick={() => loadMore(list)}>Load more</button>
    ) : null
  }

  const names = useMemo(() => new Map(properties.map((p) => [p.id, p.name])), [properties])

  async function act(run: () => Promise<unknown>, done: string) {
    try {
      await run()
      setMessage(done)
      load()
    } catch (e) {
      handle(e)
    }
  }

  async function copyHostLink(p: AdminProperty) {
    const url = `${window.location.origin}/host`
    try {
      await navigator.clipboard.writeText(url)
      setMessage(`Host login link copied. ${p.hostName} logs in there with +${p.hostPhone}.`)
    } catch {
      window.prompt('Copy the host link', url)
    }
  }

  if (editing) {
    return (
      <PropertyEditor
        existing={editing === 'new' ? null : editing}
        onDone={(saved) => {
          setEditing(null)
          if (saved) setMessage(`Saved ${saved.name}.`)
          load()
        }}
        onAuthError={onLogout}
      />
    )
  }

  const count = (n: number) => (loaded ? ` (${n})` : '')
  const newApps = apps.filter((a) => a.status === 'NEW').length
  const tabs: [AdminTab, string][] = [
    ['revenue', 'Overview'],
    ['farmhouses', `Farmhouses${count(properties.length)}`],
    ['bookings', `Bookings${count(bookings.length)}`],
    ['leads', `Leads${count(leads.length)}`],
    ['guests', `Guests${count(guests.length)}`],
    ['reviews', 'Reviews'],
    ['applications', `Host sign-ups${loaded && newApps ? ` (${newApps} new)` : ''}`],
    ...(staff.role === 'OWNER' ? ([['team', 'Team'], ['audit', 'Activity log']] as [AdminTab, string][]) : []),
  ]

  return (
    <div className="container staff admin">
      <div className="row space-between">
        <h1 className="admin-title">Team dashboard</h1>
        <div className="row">
          <span className="muted small">{staff.name} · {staff.role.toLowerCase()}</span>
          {tab === 'farmhouses' && staff.role !== 'SUPPORT' && (
            <button type="button" className="btn btn-brand" onClick={() => setEditing('new')}>
              <Icon name="plus" size={16} /> Add farmhouse
            </button>
          )}
          <button type="button" className="btn btn-ghost" onClick={onLogout}>
            Log out
          </button>
        </div>
      </div>
      <div className="tabs-scroll">
        <div className="segmented">
          {tabs.map(([id, label]) => (
            <button key={id} type="button" className={tab === id ? 'active' : ''} onClick={() => setTab(id)}>{label}</button>
          ))}
        </div>
      </div>

      {message && <p className="alert alert-ok">{message}</p>}

      {tab === 'revenue' && (revenue ? <RevenueView r={revenue} onChange={load} /> : <p className="muted">Loading…</p>)}

      {tab === 'farmhouses' && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr><th>Farmhouse</th><th>Host</th><th>Status</th><th>Plan</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {properties.map((p) => (
                <tr key={p.id}>
                  <td>
                    {p.status === 'LIVE' ? <a href={`/farmhouse/${p.slug}`} target="_blank" rel="noreferrer">{p.name}</a> : p.name}
                    <div className="muted small">{p.area} · {p.maxGuests} guests{p.demo ? ' · sample' : ''}</div>
                  </td>
                  <td>{p.hostName}<div className="muted small mono">+{p.hostPhone}</div></td>
                  <td>
                    <span className={`badge ${p.status === 'LIVE' ? '' : 'badge-warn'}`}>{p.status}</span>
                    {p.boostedUntil && Date.parse(p.boostedUntil) > Date.now() && <div><span className="badge">featured</span></div>}
                  </td>
                  <td>
                    {planLabel[p.plan]}
                    <div className={`small ${p.planUntil && p.planUntil < todayInIndia() ? 'text-error' : 'muted'}`}>
                      {p.planUntil ? `until ${prettyDate(p.planUntil)}` : 'not paid'}
                    </div>
                  </td>
                  <td>
                    <div className="row wrap-row">
                      <button type="button" className="btn btn-sm btn-outline" onClick={() => setEditing(p)}>Edit</button>
                      {p.status === 'LIVE' ? (
                        <button type="button" className="btn btn-sm btn-outline" onClick={() => act(() => adminSetStatus(p.id, 'PAUSED'), `${p.name} paused.`)}>Pause</button>
                      ) : (
                        <button type="button" className="btn btn-sm btn-dark" onClick={() => act(() => adminSetStatus(p.id, 'LIVE'), `${p.name} is live.`)}>Verified · go live</button>
                      )}
                      <button type="button" className="btn btn-sm btn-outline" onClick={() => copyHostLink(p)}>Copy host link</button>
                      <select
                        className="select-sm"
                        aria-label="Set plan"
                        value=""
                        onChange={(e) => e.target.value && act(() => adminSetPlan(p.id, e.target.value as Plan), `Plan for ${p.name} updated.`)}
                      >
                        <option value="">Set plan…</option>
                        <option value="FOUNDING">Founding, 1 year free</option>
                        <option value="MONTHLY">Monthly (paid offline)</option>
                        <option value="YEARLY">Yearly (paid offline)</option>
                        <option value="NONE">Remove plan</option>
                      </select>
                      {staff.role !== 'SUPPORT' && (
                        <a className="btn btn-sm btn-ghost" href={`/host/${p.id}`} target="_blank" rel="noreferrer">Open host page</a>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
              {properties.length === 0 && (
                <tr><td colSpan={5} className="muted">{loaded ? 'No farmhouses yet. Add the first one after the property visit.' : 'Loading…'}</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'bookings' && tools('bookings', 'Reference, guest, phone or farmhouse', ['REQUESTED', 'CONFIRMED', 'CANCELLED', 'DECLINED'])}
      {tab === 'bookings' && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr><th>Booking</th><th>Farmhouse · guest</th><th>Stay</th><th>Money</th><th>Payout</th><th>Actions</th></tr>
            </thead>
            <tbody>
              {bookings.map((b) => (
                <tr key={b.reference}>
                  <td className="mono">{b.reference}<div className="small"><StatusBadge b={b} /></div></td>
                  <td>{b.propertyName}<div className="muted small">{b.guestName} · +{b.guestPhone}</div></td>
                  <td>{slotLabel[b.slotType]}<div className="muted small">{prettyDate(b.startDate)} · {b.guests} guests</div></td>
                  <td>
                    {inr(b.total ?? 0)}
                    <div className="muted small">fee {inr((b.fee ?? 0) + (b.feeGst ?? 0))}{b.addonCommission ? ` · add-on cut ${inr(b.addonCommission)}` : ''}</div>
                    {b.refundAmount > 0 && <div className="small text-error">refunded {inr(b.refundAmount)}</div>}
                    {b.payPlan === 'PART' && <div className="muted small">part paid · {b.balanceDue > 0 ? `${inr(b.balanceDue)} due ${prettyDate(b.balanceDueOn!)}` : 'balance paid'}</div>}
                    {b.deposit > 0 && (
                      <div className={`small ${b.depositStatus === 'CLAIMED' ? 'text-error' : 'muted'}`}>
                        deposit {inr(b.deposit)} {b.depositStatus.toLowerCase()}
                        {b.depositStatus === 'CLAIMED' && ` · host asks ${inr(b.depositKept)}: “${b.depositClaim}”`}
                      </div>
                    )}
                  </td>
                  <td>{inr(b.payoutAmount)}<div className="muted small">{b.payoutStatus?.toLowerCase()}</div></td>
                  <td>
                    <div className="row wrap-row">
                      {b.payoutStatus === 'PENDING' && (
                        <button type="button" className="btn btn-sm btn-dark" onClick={() => act(() => adminPayoutPaid(b.reference), `Payout for ${b.reference} marked paid.`)}>
                          Mark paid out
                        </button>
                      )}
                      {(b.depositStatus === 'HELD' || b.depositStatus === 'CLAIMED') && (
                        <button
                          type="button"
                          className="btn btn-sm btn-outline"
                          onClick={() => {
                            const keep = window.prompt(
                              `Settle the ${inr(b.deposit)} deposit. How much goes to the host for damage? The rest is refunded to the guest.`,
                              String(b.depositStatus === 'CLAIMED' ? b.depositKept : 0),
                            )
                            if (keep !== null && keep.trim() !== '' && !Number.isNaN(Number(keep))) {
                              act(() => adminSettleDeposit(b.reference, Number(keep)), `Deposit for ${b.reference} settled.`)
                            }
                          }}
                        >
                          Settle deposit
                        </button>
                      )}
                      {b.status === 'CONFIRMED' && b.payoutStatus !== 'PAID' && (
                        <button
                          type="button"
                          className="btn btn-sm btn-outline"
                          onClick={() => {
                            const reason = window.prompt('Guarantee claim: why is this booking refunded in full?')
                            if (reason !== null) act(() => adminRefund(b.reference, reason), `${b.reference} refunded in full.`)
                          }}
                        >
                          Refund in full
                        </button>
                      )}
                      {b.amountPaid > 0 && (
                        <button
                          type="button"
                          className="btn btn-sm btn-ghost"
                          onClick={() => download(`/api/admin/bookings/${encodeURIComponent(b.reference)}/receipt.pdf`, `receipt-${b.reference}.pdf`).catch(handle)}
                        >
                          Receipt
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
              {bookings.length === 0 && <tr><td colSpan={6} className="muted">{loaded ? 'No bookings yet.' : 'Loading…'}</td></tr>}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'leads' && tools('leads', 'Reference or guest name')}
      {tab === 'leads' && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Received</th><th>Farmhouse</th><th>Guest</th><th>For</th><th>Status</th></tr></thead>
            <tbody>
              {leads.map((l) => (
                <tr key={l.id}>
                  <td className="small">{prettyDateTime(l.createdAt)}<div className="muted mono">{l.reference}</div></td>
                  <td>{names.get(l.propertyId) ?? '—'}</td>
                  <td>{l.guestName}<div className="muted small">{l.guests} guests · {l.channel === 'WHATSAPP' ? 'WhatsApp' : 'Call'}</div></td>
                  <td>{slotLabel[l.slotType]}<div className="muted small">{prettyDate(l.eventDate)}{l.nights > 1 ? ` · ${l.nights} nights` : ''}</div></td>
                  <td>{l.status.replace('_', ' ').toLowerCase()}</td>
                </tr>
              ))}
              {leads.length === 0 && <tr><td colSpan={5} className="muted">{loaded ? 'No leads yet.' : 'Loading…'}</td></tr>}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'guests' && tools('guests', 'Name or mobile number')}
      {tab === 'guests' && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Guest</th><th>Joined</th><th>Contacts used</th><th>Bought credits left</th><th>Bookings</th></tr></thead>
            <tbody>
              {guests.map((g) => (
                <tr key={g.id}>
                  <td>{g.name ?? '—'}<div className="muted small mono">+{g.phone}</div></td>
                  <td className="small">{prettyDateTime(g.createdAt)}</td>
                  <td>{g.contacts}{g.unlimitedUntil && Date.parse(g.unlimitedUntil) > Date.now() && <div><span className="badge">planner pass</span></div>}</td>
                  <td>{g.contactCredits}</td>
                  <td>{g.bookings}</td>
                </tr>
              ))}
              {guests.length === 0 && <tr><td colSpan={5} className="muted">{loaded ? 'No guests yet.' : 'Loading…'}</td></tr>}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'bookings' && moreButton('bookings')}
      {tab === 'leads' && moreButton('leads')}
      {tab === 'guests' && moreButton('guests')}

      {tab === 'reviews' && <ReviewsAdmin onError={handle} />}
      {tab === 'team' && <TeamAdmin me={staff} onError={handle} onSaved={setMessage} />}
      {tab === 'audit' && <AuditLog onError={handle} />}

      {tab === 'applications' && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Received</th><th>Farmhouse</th><th>Owner</th><th>Note</th><th>Status</th></tr></thead>
            <tbody>
              {apps.map((a) => (
                <tr key={a.id}>
                  <td className="small">{prettyDateTime(a.createdAt)}</td>
                  <td>{a.farmhouseName}<div className="muted small">{a.area}{a.maxGuests ? ` · ${a.maxGuests} guests` : ''}</div></td>
                  <td>{a.name}<div className="small"><a href={`tel:+${a.phone}`}>+{a.phone}</a></div></td>
                  <td className="small">{a.message ?? '—'}</td>
                  <td>
                    <select
                      className="select-sm"
                      value={a.status}
                      onChange={(e) => act(() => adminApplicationStatus(a.id, e.target.value as HostApplication['status']), `${a.farmhouseName} marked ${e.target.value.toLowerCase()}.`)}
                    >
                      <option value="NEW">New</option>
                      <option value="CONTACTED">Contacted</option>
                      <option value="LISTED">Listed</option>
                      <option value="REJECTED">Rejected</option>
                    </select>
                  </td>
                </tr>
              ))}
              {apps.length === 0 && <tr><td colSpan={5} className="muted">{loaded ? 'No sign-ups yet.' : 'Loading…'}</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

function RefundIssues({ issues, onChange }: { issues: RefundIssue[]; onChange: () => void }) {
  if (issues.length === 0) return null
  return (
    <section className="panel panel-warn">
      <h2>Refunds that need you ({issues.length})</h2>
      <p className="muted small">
        Razorpay refused these or they are stuck. Refund them from the Razorpay dashboard (search the payment id), then mark them done here.
      </p>
      <table className="revenue-table">
        <thead>
          <tr><th>Payment</th><th>Razorpay id</th><th>Amount</th><th>Status</th><th>Problem</th><th /></tr>
        </thead>
        <tbody>
          {issues.map((i) => (
            <tr key={i.id}>
              <td className="mono">{i.paymentReference}</td>
              <td className="mono">{i.gatewayPaymentId ?? '—'}</td>
              <td>{inr(i.amount)}</td>
              <td>{i.status.toLowerCase()} · {i.attempts} tries</td>
              <td className="small">{i.lastError ?? 'Waiting for Razorpay'}</td>
              <td>
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  onClick={() => {
                    if (confirm(`Mark the refund of ${inr(i.amount)} as done by hand?`)) adminRefundDone(i.id).then(onChange)
                  }}
                >
                  Done by hand
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}

function RevenueView({ r, onChange }: { r: Revenue; onChange: () => void }) {
  const [period, setPeriod] = useState<'thisMonth' | 'allTime'>('thisMonth')
  const p = r[period]
  const max = Math.max(1, ...p.streams.map((s) => s.net))
  return (
    <>
      <RefundIssues issues={r.refundIssues} onChange={onChange} />
      <div className="stats">
        <div><strong>{inr(p.net)}</strong><span>earned after GST · {p.label.toLowerCase()}</span></div>
        <div><strong>{r.liveListings}</strong><span>live farmhouses ({r.foundingListings} founding, {r.paidListings} paid)</span></div>
        <div><strong>{inr(r.payoutsPending)}</strong><span>owed to hosts</span></div>
        <div><strong>{r.contactsThisMonth}</strong><span>host contacts this month · {r.guests} guests</span></div>
      </div>
      <section className="panel">
        <div className="row space-between">
          <h2>Where the money comes from</h2>
          <div className="segmented small-seg">
            <button type="button" className={period === 'thisMonth' ? 'active' : ''} onClick={() => setPeriod('thisMonth')}>This month</button>
            <button type="button" className={period === 'allTime' ? 'active' : ''} onClick={() => setPeriod('allTime')}>All time</button>
          </div>
        </div>
        <div className="table-wrap">
          <table className="revenue-table">
            <thead><tr><th>Stream</th><th>Sales</th><th>Collected</th><th>GST</th><th>We keep</th><th className="bar-col" /></tr></thead>
            <tbody>
              {p.streams.map((s) => (
                <tr key={s.key}>
                  <td>{s.label}</td>
                  <td>{s.count}</td>
                  <td>{inr(s.gross)}</td>
                  <td className="muted">{inr(s.gst)}</td>
                  <td><strong>{inr(s.net)}</strong></td>
                  <td className="bar-col"><span className="bar" style={{ width: `${(s.net / max) * 100}%` }} /></td>
                </tr>
              ))}
              <tr className="total-row">
                <td>Total</td><td /><td>{inr(p.gross)}</td><td className="muted">{inr(p.gst)}</td><td><strong>{inr(p.net)}</strong></td><td className="bar-col" />
              </tr>
            </tbody>
          </table>
        </div>
        <p className="muted small">
          Paid bookings worth {inr(r.bookingValue)} went through the site. Hosts have been paid {inr(r.payoutsPaid)} and are owed{' '}
          {inr(r.payoutsPending)}. Refunds so far: {inr(r.refunds)}. {r.boosted} farmhouse{r.boosted === 1 ? ' is' : 's are'} boosted now.
        </p>
      </section>
      <GstRegister />
    </>
  )
}

function GstRegister() {
  const months = recentMonths()
  const [month, setMonth] = useState(months[0])
  const [error, setError] = useState<string | null>(null)
  return (
    <section className="panel">
      <h2>GST invoices</h2>
      <p className="muted small">
        Every fee, pack, pass, plan and boost gets a numbered tax invoice. Download a month’s invoices as a spreadsheet for your GST return (GSTR-1).
      </p>
      <div className="row">
        <select value={month} onChange={(e) => setMonth(e.target.value)} aria-label="Month">
          {months.map((m) => <option key={m} value={m}>{monthLabel(m)}</option>)}
        </select>
        <button
          type="button"
          className="btn btn-outline btn-sm"
          onClick={() => download(`/api/admin/invoices.csv?month=${month}`, `invoices-${month}.csv`).catch((e: Error) => setError(e.message))}
        >
          <Icon name="download" size={16} /> Download CSV
        </button>
      </div>
      {error && <p className="alert alert-error">{error}</p>}
    </section>
  )
}

interface Draft {
  name: string
  area: string
  address: string
  latitude: string
  longitude: string
  description: string
  houseRules: string
  maxGuests: string
  bedrooms: string
  hasPool: boolean
  amenities: string
  photoUrls: string
  dayUsePriceMin: string
  dayUsePriceMax: string
  nightPriceMin: string
  nightPriceMax: string
  baseGuests: string
  extraGuestPrice: string
  instantBook: boolean
  securityDeposit: string
  hostName: string
  hostPhone: string
}

const str = (n?: number) => (n == null ? '' : String(n))
const num = (s: string) => (s.trim() === '' ? undefined : Number(s))

function toDraft(p: AdminProperty | null): Draft {
  return {
    name: p?.name ?? '',
    area: p?.area ?? '',
    address: p?.address ?? '',
    latitude: str(p?.latitude),
    longitude: str(p?.longitude),
    description: p?.description ?? '',
    houseRules: p?.houseRules ?? 'Music off by 10 PM. No outside DJ without the host’s permission.',
    maxGuests: str(p?.maxGuests),
    bedrooms: str(p?.bedrooms ?? 0),
    hasPool: p?.hasPool ?? false,
    amenities: p?.amenities.join(', ') ?? '',
    photoUrls: p?.photoUrls.join('\n') ?? '',
    dayUsePriceMin: str(p?.dayUsePriceMin),
    dayUsePriceMax: str(p?.dayUsePriceMax),
    nightPriceMin: str(p?.nightPriceMin),
    nightPriceMax: str(p?.nightPriceMax),
    baseGuests: str(p?.baseGuests),
    extraGuestPrice: str(p?.extraGuestPrice),
    instantBook: p?.instantBook ?? true,
    securityDeposit: str(p?.securityDeposit),
    hostName: p?.hostName ?? '',
    hostPhone: p ? `+${p.hostPhone}` : '',
  }
}

function fromDraft(d: Draft): PropertyForm {
  return {
    name: d.name,
    area: d.area,
    address: d.address,
    latitude: num(d.latitude),
    longitude: num(d.longitude),
    description: d.description,
    houseRules: d.houseRules,
    maxGuests: Number(d.maxGuests),
    bedrooms: Number(d.bedrooms || 0),
    hasPool: d.hasPool,
    amenities: d.amenities.split(',').map((s) => s.trim()).filter(Boolean),
    photoUrls: d.photoUrls.split('\n').map((s) => s.trim()).filter(Boolean),
    dayUsePriceMin: num(d.dayUsePriceMin),
    dayUsePriceMax: num(d.dayUsePriceMax),
    nightPriceMin: num(d.nightPriceMin),
    nightPriceMax: num(d.nightPriceMax),
    baseGuests: num(d.baseGuests),
    extraGuestPrice: num(d.extraGuestPrice),
    instantBook: d.instantBook,
    securityDeposit: num(d.securityDeposit),
    hostName: d.hostName,
    hostPhone: d.hostPhone,
  }
}

function PropertyEditor({
  existing,
  onDone,
  onAuthError,
}: {
  existing: AdminProperty | null
  onDone: (saved: AdminProperty | null) => void
  onAuthError: () => void
}) {
  const [draft, setDraft] = useState<Draft>(() => toDraft(existing))
  const { config } = useSite()
  const existingId = existing?.id
  const loadSpecials = useCallback(
    () => (existingId ? adminSpecialPrices(existingId) : Promise.resolve([])),
    [existingId],
  )
  const [error, setError] = useState<string | null>(null)
  const [fields, setFields] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  const set = (key: keyof Draft) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) =>
    setDraft({ ...draft, [key]: e.target.type === 'checkbox' ? (e.target as HTMLInputElement).checked : e.target.value })

  async function save(e: React.FormEvent) {
    e.preventDefault()
    setSaving(true)
    setError(null)
    setFields({})
    try {
      const form = fromDraft(draft)
      const saved = existing ? await adminUpdate(existing.id, form) : await adminCreate(form)
      onDone(saved)
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return onAuthError()
      setError(err instanceof Error ? err.message : 'Could not save')
      if (err instanceof ApiError && err.fields) setFields(err.fields)
    } finally {
      setSaving(false)
    }
  }

  const field = (key: keyof Draft, label: string, props: React.InputHTMLAttributes<HTMLInputElement> = {}) => (
    <label>
      {label}
      <input value={draft[key] as string} onChange={set(key)} {...props} />
      {fields[key] && <span className="field-error">{fields[key]}</span>}
    </label>
  )

  return (
    <form className="container staff editor" onSubmit={save}>
      <h1>{existing ? `Edit ${existing.name}` : 'Add a farmhouse'}</h1>
      {!existing && (
        <p className="muted small">New farmhouses stay hidden until you mark them verified after the visit.</p>
      )}

      <fieldset>
        <legend>Listing</legend>
        {field('name', 'Farmhouse name', { required: true, maxLength: 150 })}
        {field('area', 'Area (e.g. Chhattarpur, Sohna Road)', { required: true, maxLength: 80 })}
        {field('address', 'Full address (team only)', { required: true, maxLength: 500 })}
        <div className="two">
          {field('latitude', 'Latitude', { inputMode: 'decimal' })}
          {field('longitude', 'Longitude', { inputMode: 'decimal' })}
        </div>
        <div className="two">
          {field('maxGuests', 'Max guests', { required: true, type: 'number', min: 1 })}
          {field('bedrooms', 'Rooms', { type: 'number', min: 0 })}
        </div>
        <label className="check">
          <input type="checkbox" checked={draft.hasPool} onChange={set('hasPool')} /> Has a pool
        </label>
        {field('amenities', 'Amenities, separated by commas', { placeholder: 'Pool, Lawn, Power backup, Parking' })}
        <label>
          Description
          <textarea rows={4} value={draft.description} onChange={set('description')} maxLength={5000} />
        </label>
        <label>
          House rules
          <textarea rows={3} value={draft.houseRules} onChange={set('houseRules')} maxLength={3000} />
        </label>
        <div className="field">
          <span>Photos (the first is the cover)</span>
          <PhotoManager
            urls={draft.photoUrls.split('\n').filter(Boolean)}
            onChange={(urls) => setDraft((d) => ({ ...d, photoUrls: urls.join('\n') }))}
            sign={() => signTeamUpload(existingId)}
            uploadEnabled={config?.services.photoUpload ?? false}
            allowLinks
          />
        </div>
      </fieldset>

      <fieldset>
        <legend>Prices in ₹ (give day-use, night or both)</legend>
        <p className="muted small">Weekend = Saturday and Sunday for day-use, Friday and Saturday for nights. Leave the weekend price empty if it’s the same.</p>
        <div className="two">
          {field('dayUsePriceMin', 'Day-use, weekday', { type: 'number', min: 1 })}
          {field('dayUsePriceMax', 'Day-use, weekend', { type: 'number', min: 1 })}
        </div>
        <div className="two">
          {field('nightPriceMin', 'Night, weekday', { type: 'number', min: 1 })}
          {field('nightPriceMax', 'Night, weekend', { type: 'number', min: 1 })}
        </div>
        <div className="two">
          {field('baseGuests', 'Guests included in the price (optional)', { type: 'number', min: 1 })}
          {field('extraGuestPrice', 'Price per extra guest, per day or night', { type: 'number', min: 1 })}
        </div>
        {field('securityDeposit', 'Refundable security deposit (optional)', { type: 'number', min: 1 })}
        <label className="check">
          <input type="checkbox" checked={draft.instantBook} onChange={set('instantBook')} /> Instant booking (guests book without waiting for the host). Untick if the host must accept each booking first.
        </label>
      </fieldset>

      {existing && (
        <fieldset>
          <legend>Special-date prices</legend>
          <SpecialPrices
            dayUse={existing.dayUsePriceMin != null}
            night={existing.nightPriceMin != null}
            load={loadSpecials}
            save={(sp) => adminSaveSpecialPrice(existing.id, sp)}
            remove={(day) => adminDeleteSpecialPrice(existing.id, day)}
          />
        </fieldset>
      )}

      <fieldset>
        <legend>Who answers enquiries</legend>
        <p className="muted small">The owner or the manager they named. Guests reach this number on WhatsApp.</p>
        {field('hostName', 'Name', { required: true, maxLength: 120 })}
        {field('hostPhone', 'Mobile number', { required: true, inputMode: 'tel', placeholder: '+91 98xxx xxxxx' })}
      </fieldset>

      {error && <p className="alert alert-error">{error}</p>}
      {Object.entries(fields)
        .filter(([k]) => !(k in draft))
        .map(([k, v]) => (
          <p key={k} className="alert alert-error">
            {v}
          </p>
        ))}

      <div className="row">
        <button type="submit" className="btn btn-brand" disabled={saving}>
          {saving ? 'Saving…' : 'Save'}
        </button>
        <button type="button" className="btn btn-outline" onClick={() => onDone(null)}>
          Cancel
        </button>
      </div>
    </form>
  )
}

function ReviewsAdmin({ onError }: { onError: (e: unknown) => void }) {
  const [rows, setRows] = useState<ReviewView[] | null>(null)
  const load = useCallback(() => {
    adminReviews().then(setRows).catch(onError)
  }, [onError])
  useEffect(load, [load])
  if (!rows) return <p className="muted">Loading…</p>
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr><th>Farmhouse</th><th>Guest</th><th>Rating</th><th>Review</th><th /></tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.bookingReference} className={r.hidden ? 'muted' : ''}>
              <td>{r.propertyName}<div className="muted small mono">{r.bookingReference}</div></td>
              <td>{r.guestName}<div className="muted small">stayed {prettyDate(r.stayedOn)}</div></td>
              <td>{'★'.repeat(r.rating)}</td>
              <td className="small prewrap">{r.body || '—'}{r.hostReply && <div className="muted">Host: {r.hostReply}</div>}</td>
              <td>
                <button
                  type="button"
                  className="btn btn-sm btn-ghost"
                  onClick={() => adminHideReview(r.bookingReference, !r.hidden).then(load).catch(onError)}
                >
                  {r.hidden ? 'Show' : 'Hide'}
                </button>
              </td>
            </tr>
          ))}
          {rows.length === 0 && <tr><td colSpan={5} className="muted">No reviews yet.</td></tr>}
        </tbody>
      </table>
    </div>
  )
}

const roleHelp: Record<StaffRole, string> = {
  OWNER: 'Everything, including this team list and the activity log',
  MANAGER: 'Listings, bookings, refunds and payouts',
  SUPPORT: 'Can look at everything, answer host sign-ups and hide reviews; can’t change listings or money',
}

function TeamAdmin({ me, onError, onSaved }: { me: StaffMe; onError: (e: unknown) => void; onSaved: (m: string) => void }) {
  const [rows, setRows] = useState<StaffMember[] | null>(null)
  const [form, setForm] = useState({ phone: '', name: '', role: 'SUPPORT' as StaffRole })
  const load = useCallback(() => {
    adminStaff().then(setRows).catch(onError)
  }, [onError])
  useEffect(load, [load])

  async function save(m: { phone: string; name: string; role: StaffRole; active: boolean }, done: string) {
    try {
      await adminSaveStaff(m)
      onSaved(done)
      load()
    } catch (e) {
      onError(e)
    }
  }

  return (
    <div className="stack">
      <form
        className="panel row wrap"
        onSubmit={(e) => {
          e.preventDefault()
          save({ ...form, active: true }, `${form.name} added. They log in at /admin with their mobile number.`)
          setForm({ phone: '', name: '', role: 'SUPPORT' })
        }}
      >
        <label className="field">
          <span>Name</span>
          <input required maxLength={100} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
        </label>
        <label className="field">
          <span>Mobile number</span>
          <input required inputMode="tel" value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
        </label>
        <label className="field">
          <span>Role</span>
          <select value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value as StaffRole })}>
            <option value="SUPPORT">Support</option>
            <option value="MANAGER">Manager</option>
            <option value="OWNER">Owner</option>
          </select>
        </label>
        <button className="btn btn-brand" type="submit">Add to team</button>
        <p className="muted small">{roleHelp[form.role]}.</p>
      </form>
      {rows === null ? (
        <p className="muted">Loading…</p>
      ) : (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Name</th><th>Mobile</th><th>Role</th><th>Status</th><th /></tr></thead>
            <tbody>
              {rows.map((m) => (
                <tr key={m.phone}>
                  <td>{m.name}</td>
                  <td className="mono">+{m.phone}</td>
                  <td>
                    <select
                      value={m.role}
                      disabled={m.phone === me.phone}
                      onChange={(e) => save({ ...m, role: e.target.value as StaffRole }, `${m.name} is now ${e.target.value.toLowerCase()}.`)}
                    >
                      <option value="SUPPORT">Support</option>
                      <option value="MANAGER">Manager</option>
                      <option value="OWNER">Owner</option>
                    </select>
                  </td>
                  <td>{m.active ? 'Active' : 'Removed'}</td>
                  <td>
                    {m.phone !== me.phone && (
                      <button
                        type="button"
                        className="btn btn-sm btn-ghost"
                        onClick={() => save({ ...m, active: !m.active }, m.active ? `${m.name} removed from the team.` : `${m.name} is back on the team.`)}
                      >
                        {m.active ? 'Remove' : 'Restore'}
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {rows.length === 0 && (
                <tr><td colSpan={5} className="muted">Only the owners set in the server settings so far.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

function AuditLog({ onError }: { onError: (e: unknown) => void }) {
  const [rows, setRows] = useState<AuditEntry[]>([])
  const [q, setQ] = useState('')
  const [more, setMore] = useState(false)

  const load = useCallback(
    (search: string, before?: number) => {
      adminAudit(search, before)
        .then((r) => {
          setRows((old) => (before ? [...old, ...r] : r))
          setMore(r.length === 100)
        })
        .catch(onError)
    },
    [onError],
  )
  useEffect(() => load(''), [load])

  return (
    <div className="stack">
      <form className="row" onSubmit={(e) => { e.preventDefault(); load(q) }}>
        <input placeholder="Search: name, booking reference, action" value={q} onChange={(e) => setQ(e.target.value)} />
        <button className="btn btn-outline" type="submit">Search</button>
      </form>
      <div className="table-wrap">
        <table>
          <thead><tr><th>When</th><th>Who</th><th>What</th><th>Result</th><th>Details</th></tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id}>
                <td className="nowrap">{prettyDateTime(r.at)}</td>
                <td>{r.staffName}<br /><span className="muted small">{r.ip}</span></td>
                <td className="mono small">{r.action}</td>
                <td>{r.status < 400 ? 'Done' : `Failed (${r.status})`}</td>
                <td className="mono small audit-detail">{r.detail}</td>
              </tr>
            ))}
            {rows.length === 0 && <tr><td colSpan={5} className="muted">Nothing yet.</td></tr>}
          </tbody>
        </table>
      </div>
      {more && (
        <button type="button" className="btn btn-outline" onClick={() => load(q, rows[rows.length - 1]?.id)}>Load more</button>
      )}
    </div>
  )
}

function ListTools({
  query,
  placeholder,
  statuses,
  onSearch,
  onCsv,
}: {
  query: ListQuery
  placeholder: string
  statuses?: string[]
  onSearch: (q: ListQuery) => void
  onCsv: () => void
}) {
  const [q, setQ] = useState(query.q ?? '')
  const [status, setStatus] = useState(query.status ?? '')
  return (
    <form
      className="row wrap list-tools"
      onSubmit={(e) => {
        e.preventDefault()
        onSearch({ q: q.trim() || undefined, status: status || undefined })
      }}
    >
      <input type="search" placeholder={`Search: ${placeholder}`} value={q} onChange={(e) => setQ(e.target.value)} />
      {statuses && (
        <select value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          {statuses.map((s) => <option key={s} value={s}>{s.toLowerCase()}</option>)}
        </select>
      )}
      <button className="btn btn-outline" type="submit">Search</button>
      <button className="btn btn-ghost" type="button" onClick={onCsv}>Download CSV</button>
    </form>
  )
}
