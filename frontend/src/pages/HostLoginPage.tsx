import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getMyHosting, type Hosting } from '../api'
import { Icon } from '../components/Icon'
import { useSite } from '../site'

/** Hosts log in with the mobile number on their listing, then open their farmhouse's dashboard. */
export function HostLoginPage() {
  const { me, ready, ensureLogin, config } = useSite()
  const [farms, setFarms] = useState<Hosting[] | null>(null)

  useEffect(() => {
    if (me) getMyHosting().then(setFarms).catch(() => setFarms([]))
  }, [me])

  return (
    <div className="container narrow host-login">
      <span className="trust-icon"><Icon name="home" size={22} /></span>
      <h1>Host login</h1>
      <p className="muted">Log in with the mobile number on your listing to see enquiries, bookings, payouts and your plan.</p>

      {ready && !me && (
        <button type="button" className="btn btn-brand btn-lg" onClick={() => ensureLogin('Use the mobile number the team has on your listing.')}>
          Log in with mobile number
        </button>
      )}

      {me && farms === null && <p className="muted">Looking up your farmhouses…</p>}
      {me && farms && farms.length > 0 && (
        <ul className="host-farms">
          {farms.map((f) => (
            <li key={f.hostToken}>
              <div>
                <strong>{f.name}</strong>
                <span className="muted small">{f.area} · {f.status === 'LIVE' ? 'live' : f.status.toLowerCase()}</span>
              </div>
              <Link to={`/host/${f.hostToken}`} className="btn btn-dark">Open dashboard</Link>
            </li>
          ))}
        </ul>
      )}
      {me && farms && farms.length === 0 && (
        <div className="alert alert-info">
          No farmhouse is listed with +{me.phone}. Use the private link the team sent you on WhatsApp, or{' '}
          <Link to="/list-your-farmhouse">ask to list your farmhouse</Link>.
        </div>
      )}
      {config?.demo.otpOnScreen && (
        <p className="muted small">
          Demo: log in as a sample host with <span className="mono">90000 00101</span> (Green Valley Farms) up to{' '}
          <span className="mono">90000 00112</span>. In demo mode only sample farmhouses open this way; real hosts use their private link.
        </p>
      )}
    </div>
  )
}
