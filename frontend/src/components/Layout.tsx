import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { useSite } from '../site'
import { Icon } from './Icon'

const YEAR = new Date().getFullYear()

export function Logo() {
  return (
    <Link to="/" className="logo" aria-label="Weekend home">
      <svg viewBox="0 0 32 32" width="32" height="32" aria-hidden="true">
        <rect width="32" height="32" rx="9" fill="var(--brand)" />
        <path d="M7 15.5 16 8l9 7.5" fill="none" stroke="#fff" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
        <path d="M10 14v10h12V14" fill="none" stroke="#fff" strokeWidth="2.4" strokeLinejoin="round" />
        <path d="M14.5 24v-5h3v5" fill="none" stroke="#fff" strokeWidth="2.2" strokeLinejoin="round" />
      </svg>
      <span>weekend</span>
    </Link>
  )
}

interface InstallPrompt extends Event {
  prompt: () => Promise<void>
}

/** "Install app" appears when the browser offers to add the site to the home screen. */
function useInstallPrompt() {
  const [prompt, setPrompt] = useState<InstallPrompt | null>(null)
  useEffect(() => {
    const on = (e: Event) => {
      e.preventDefault()
      setPrompt(e as InstallPrompt)
    }
    window.addEventListener('beforeinstallprompt', on)
    return () => window.removeEventListener('beforeinstallprompt', on)
  }, [])
  return prompt
    ? async () => {
        await prompt.prompt()
        setPrompt(null)
      }
    : null
}

function AccountButton() {
  const { me, ensureLogin } = useSite()
  if (me) {
    const initial = (me.name ?? '').trim().slice(0, 1).toUpperCase() || <Icon name="user" size={16} />
    return (
      <Link to="/account" className="account-btn" aria-label="Your account">
        <Icon name="menu" size={16} />
        <span className="avatar avatar-sm">{initial}</span>
      </Link>
    )
  }
  return (
    <button type="button" className="account-btn" onClick={() => ensureLogin()} aria-label="Log in">
      <Icon name="menu" size={16} />
      <span className="avatar avatar-sm avatar-empty">
        <Icon name="user" size={16} />
      </span>
      <span className="account-label">Log in</span>
    </button>
  )
}

declare global {
  interface Window {
    dataLayer?: unknown[]
    gtag?: (...args: unknown[]) => void
  }
}

/** Google Analytics 4, only when GA_MEASUREMENT_ID is set. Team and host pages are not tracked. */
function useAnalytics(id: string | undefined, privatePage: boolean) {
  const { pathname, search } = useLocation()
  useEffect(() => {
    if (!id || window.gtag) return
    window.dataLayer = window.dataLayer || []
    window.gtag = function gtag() {
      // gtag expects the arguments object itself.
      // eslint-disable-next-line prefer-rest-params
      window.dataLayer!.push(arguments)
    }
    window.gtag('js', new Date())
    window.gtag('config', id, { send_page_view: false, anonymize_ip: true })
    const s = document.createElement('script')
    s.async = true
    s.src = `https://www.googletagmanager.com/gtag/js?id=${encodeURIComponent(id)}`
    document.head.appendChild(s)
  }, [id])
  useEffect(() => {
    if (!id || !window.gtag || privatePage) return
    window.gtag('event', 'page_view', { page_path: pathname + search, page_location: window.location.href })
  }, [id, pathname, search, privatePage])
}

export function Layout() {
  const { pathname } = useLocation()
  const { config } = useSite()
  const install = useInstallPrompt()
  const team = pathname.startsWith('/admin')
  const hostPage = pathname.startsWith('/host/')
  const staff = team || hostPage
  const testSite = config?.demo.payments || config?.demo.otpOnScreen

  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])
  useAnalytics(config?.services.gaMeasurementId, team || hostPage)

  return (
    <div className="app">
      {testSite && (
        <div className="demo-banner">
          Test site: payments and login codes are simulated. Nothing here is a real booking.
        </div>
      )}
      <header className="header">
        <div className="container header-inner">
          <Logo />
          {staff ? (
            <span className="header-note">{team ? 'Team' : 'Host'} dashboard</span>
          ) : (
            <nav className="nav" aria-label="Main">
              <NavLink to="/how-it-works" className="nav-link hide-sm">
                How it works
              </NavLink>
              <NavLink to="/list-your-farmhouse" className="nav-link hide-sm">
                List your farmhouse
              </NavLink>
              <NavLink to="/host" end className="nav-link hide-sm">
                Host login
              </NavLink>
              {install && (
                <button type="button" className="nav-link install-btn" onClick={install}>
                  <Icon name="download" size={16} /> <span>Install app</span>
                </button>
              )}
              <AccountButton />
            </nav>
          )}
        </div>
      </header>
      <main className={staff ? 'main main-staff' : 'main'}>
        <Outlet />
      </main>
      <footer className="footer">
        <div className="container footer-inner">
          <div>
            <Logo />
            <p className="muted">Farmhouses for day-outs, parties and stays across Delhi, Gurugram, Noida and Faridabad.</p>
          </div>
          <div>
            <h4>Guests</h4>
            <ul className="footer-links">
              <li><Link to="/">Find a farmhouse</Link></li>
              <li><Link to="/how-it-works">How booking works</Link></li>
              <li><Link to="/refund-policy">Cancellation and refunds</Link></li>
              <li><Link to="/help">Help and support</Link></li>
              <li><Link to="/account">Your trips</Link></li>
            </ul>
          </div>
          <div>
            <h4>Hosts</h4>
            <ul className="footer-links">
              <li><Link to="/list-your-farmhouse">List your farmhouse</Link></li>
              <li><Link to="/list-your-farmhouse#plans">Plans and prices</Link></li>
              <li><Link to="/host">Host login</Link></li>
              <li><Link to="/admin">Team login</Link></li>
            </ul>
          </div>
          <div>
            <h4>Company</h4>
            <ul className="footer-links">
              <li><Link to="/contact">Contact us</Link></li>
              <li><Link to="/terms">Terms of use</Link></li>
              <li><Link to="/privacy">Privacy policy</Link></li>
            </ul>
          </div>
          <div>
            <h4>Booking safely</h4>
            <p className="muted">
              Pay on {config?.brandName ?? 'Weekend'} to get the booking guarantee. If you deal with a host directly, visit or video-call the farmhouse before paying any advance.
            </p>
          </div>
        </div>
        <div className="container footer-base muted">
          © {YEAR} {config?.business.companyName ?? config?.brandName ?? 'Weekend'} · 0% commission on rent
        </div>
      </footer>
      <MobileNav staff={staff} />
    </div>
  )
}

/** App-style tab bar on phones. */
function MobileNav({ staff }: { staff: boolean }) {
  const { me, ensureLogin } = useSite()
  const { pathname } = useLocation()
  if (staff || pathname.startsWith('/farmhouse/')) return null
  return (
    <nav className="tabbar" aria-label="App">
      <NavLink to="/" end>
        <Icon name="search" size={22} />
        <span>Explore</span>
      </NavLink>
      <NavLink to="/account" end onClick={(e) => {
        if (!me) {
          e.preventDefault()
          ensureLogin()
        }
      }}>
        <Icon name="ticket" size={22} />
        <span>Trips</span>
      </NavLink>
      <NavLink to="/list-your-farmhouse">
        <Icon name="home" size={22} />
        <span>Host</span>
      </NavLink>
      <NavLink to="/help">
        <Icon name="shield" size={22} />
        <span>Help</span>
      </NavLink>
    </nav>
  )
}
