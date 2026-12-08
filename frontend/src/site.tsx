// App-wide state: site settings, the logged-in guest, and the checkout dialog.
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import {
  confirmGatewayPayment,
  createGatewayOrder,
  demoCompletePayment,
  getPayment,
  getConfig,
  getMe,
  logoutAllSessions,
  logoutSession,
  sendLoginCode,
  verifyLoginCode,
  ApiError,
  type Checkout,
  type Me,
  type SiteConfig,
} from './api'
import { Modal } from './components/Modal'
import { Turnstile } from './components/Turnstile'
import { Icon } from './components/Icon'
import { inr } from './format'

// The login lives in an httpOnly cookie the server sets; page scripts never see it.
// Older versions kept a token in localStorage: remove it.
try {
  localStorage.removeItem('weekend-session')
} catch {
  // Storage blocked: nothing to clean up.
}

interface Site {
  config: SiteConfig | null
  me: Me | null
  /** True once we know whether the visitor is logged in. */
  ready: boolean
  refreshMe: () => Promise<void>
  /** Opens the login dialog if needed. Resolves true once logged in. */
  ensureLogin: (reason?: string) => Promise<boolean>
  logout: () => Promise<void>
  /** Logs this number out on every phone and computer. */
  logoutEverywhere: () => Promise<void>
  /** Opens the checkout for a payment. Resolves true if it was paid. */
  pay: (checkout: Checkout) => Promise<boolean>
}

const SiteContext = createContext<Site | null>(null)

export function useSite(): Site {
  const site = useContext(SiteContext)
  if (!site) throw new Error('useSite outside SiteProvider')
  return site
}

export function SiteProvider({ children }: { children: React.ReactNode }) {
  const [config, setConfig] = useState<SiteConfig | null>(null)
  const [me, setMe] = useState<Me | null>(null)
  const [ready, setReady] = useState(false)
  const [login, setLogin] = useState<{ reason?: string } | null>(null)
  const [checkout, setCheckout] = useState<Checkout | null>(null)
  const loginDone = useRef<((ok: boolean) => void) | null>(null)
  const payDone = useRef<((ok: boolean) => void) | null>(null)

  useEffect(() => {
    getConfig()
      .then((c) => {
        setConfig(c)
        // Error reports go to Sentry only when SENTRY_DSN is set; the library loads separately so it costs
        // nothing otherwise. Phone numbers and other personal data are not sent.
        if (c.services.sentryDsn) {
          import('@sentry/react')
            .then((Sentry) =>
              Sentry.init({
                dsn: c.services.sentryDsn,
                environment: c.services.environment,
                sendDefaultPii: false,
                tracesSampleRate: 0,
                beforeSend(event) {
                  return JSON.parse(JSON.stringify(event).replace(/\b(91)?[6-9]\d{9}\b/g, '[phone]'))
                },
              }),
            )
            .catch(() => {
              // Monitoring must never break the site.
            })
        }
      })
      .catch(() => setConfig(null))
  }, [])

  const refreshMe = useCallback(async () => {
    try {
      setMe(await getMe())
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) setMe(null)
    } finally {
      setReady(true)
    }
  }, [])

  useEffect(() => {
    refreshMe()
  }, [refreshMe])

  const ensureLogin = useCallback(
    (reason?: string) => {
      if (me) return Promise.resolve(true)
      setLogin({ reason })
      return new Promise<boolean>((resolve) => {
        loginDone.current = resolve
      })
    },
    [me],
  )

  const logout = useCallback(async () => {
    try {
      await logoutSession()
    } catch {
      // Already gone on the server.
    }
    setMe(null)
  }, [])

  const logoutEverywhere = useCallback(async () => {
    await logoutAllSessions()
    setMe(null)
  }, [])

  const pay = useCallback((c: Checkout) => {
    setCheckout(c)
    return new Promise<boolean>((resolve) => {
      payDone.current = resolve
    })
  }, [])

  const site = useMemo(
    () => ({ config, me, ready, refreshMe, ensureLogin, logout, logoutEverywhere, pay }),
    [config, me, ready, refreshMe, ensureLogin, logout, logoutEverywhere, pay],
  )

  return (
    <SiteContext.Provider value={site}>
      {children}
      {login && (
        <LoginDialog
          reason={login.reason}
          onDone={(m) => {
            setMe(m)
            setLogin(null)
            loginDone.current?.(true)
          }}
          onClose={() => {
            setLogin(null)
            loginDone.current?.(false)
          }}
        />
      )}
      {checkout && (
        <CheckoutDialog
          checkout={checkout}
          demo={config?.demo.payments ?? true}
          brandName={config?.brandName ?? 'Weekend'}
          phone={me?.phone}
          onClose={(paid) => {
            setCheckout(null)
            payDone.current?.(paid)
          }}
        />
      )}
    </SiteContext.Provider>
  )
}

function LoginDialog({
  reason,
  onDone,
  onClose,
}: {
  reason?: string
  onDone: (me: Me) => void
  onClose: () => void
}) {
  const [step, setStep] = useState<'phone' | 'code'>('phone')
  const [phone, setPhone] = useState('')
  const [code, setCode] = useState('')
  const [demoCode, setDemoCode] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [needCheck, setNeedCheck] = useState(false)
  const [resendIn, setResendIn] = useState(0)
  const { config } = useSite()
  const siteKey = config?.services.turnstileSiteKey

  useEffect(() => {
    if (resendIn <= 0) return
    const t = window.setTimeout(() => setResendIn(resendIn - 1), 1000)
    return () => window.clearTimeout(t)
  }, [resendIn])

  async function requestCode(captchaToken?: string) {
    setError(null)
    setBusy(true)
    try {
      const res = await sendLoginCode(phone, captchaToken)
      setDemoCode(res.demoCode ?? null)
      setNeedCheck(false)
      setStep('code')
      setResendIn(30)
    } catch (err) {
      if (err instanceof ApiError && err.code === 'CAPTCHA_REQUIRED' && siteKey) {
        setNeedCheck(true)
        setStep('phone')
      } else {
        setError(err instanceof Error ? err.message : 'Could not send the code')
      }
    } finally {
      setBusy(false)
    }
  }

  function send(e: React.FormEvent) {
    e.preventDefault()
    requestCode()
  }

  async function verify(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await verifyLoginCode(phone, code)
      onDone(res.me)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not log in')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title="Log in or sign up" onClose={onClose}>
      {reason && <p className="muted">{reason}</p>}
      {step === 'phone' ? (
        <form onSubmit={send} className="stack">
          <label className="field">
            <span>Mobile number</span>
            <div className="phone-input">
              <span>+91</span>
              <input
                inputMode="tel"
                autoComplete="tel-national"
                placeholder="98xxx xxxxx"
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                required
                maxLength={16}
              />
            </div>
          </label>
          <p className="muted small">We’ll send a 6-digit code by SMS. Your number is never shown to hosts.</p>
          {needCheck && siteKey && (
            <>
              <p className="muted small">Quick check that you’re not a robot:</p>
              <Turnstile siteKey={siteKey} onToken={(t) => requestCode(t)} />
            </>
          )}
          {error && <p className="alert alert-error">{error}</p>}
          <button type="submit" className="btn btn-brand btn-block btn-lg" disabled={busy}>
            {busy ? 'Sending…' : 'Continue'}
          </button>
        </form>
      ) : (
        <form onSubmit={verify} className="stack">
          <p>
            Enter the code sent to <strong>+91 {phone.replace(/\D/g, '').slice(-10)}</strong>{' '}
            <button type="button" className="link-btn" onClick={() => setStep('phone')}>
              Change
            </button>
          </p>
          {demoCode && (
            <p className="alert alert-info">
              <Icon name="info" size={16} /> Demo mode: no SMS is sent. Your code is <strong className="mono">{demoCode}</strong>
            </p>
          )}
          <label className="field">
            <span>6-digit code</span>
            <input
              className="otp-input"
              inputMode="numeric"
              autoComplete="one-time-code"
              maxLength={6}
              value={code}
              onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
              required
            />
          </label>
          {error && <p className="alert alert-error">{error}</p>}
          <button type="submit" className="btn btn-brand btn-block btn-lg" disabled={busy || code.length !== 6}>
            {busy ? 'Checking…' : 'Log in'}
          </button>
          <p className="muted small center">
            Didn’t get it?{' '}
            {resendIn > 0 ? (
              <>Resend in {resendIn}s</>
            ) : (
              <button type="button" className="link-btn" disabled={busy} onClick={() => requestCode()}>
                Send a new code
              </button>
            )}
          </p>
        </form>
      )}
    </Modal>
  )
}

// Razorpay's checkout script, loaded only when someone pays.
interface RazorpayResponse {
  razorpay_order_id: string
  razorpay_payment_id: string
  razorpay_signature: string
}
interface RazorpayInstance {
  open(): void
  on(event: 'payment.failed', cb: (r: { error?: { description?: string } }) => void): void
}
declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => RazorpayInstance
  }
}

let razorpayScript: Promise<void> | null = null
function loadRazorpay(): Promise<void> {
  if (window.Razorpay) return Promise.resolve()
  razorpayScript ??= new Promise<void>((resolve, reject) => {
    const s = document.createElement('script')
    s.src = 'https://checkout.razorpay.com/v1/checkout.js'
    s.async = true
    s.onload = () => resolve()
    s.onerror = () => {
      razorpayScript = null
      reject(new Error('Could not load the payment window. Check your connection and try again.'))
    }
    document.head.appendChild(s)
  })
  return razorpayScript
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

function CheckoutDialog({
  checkout,
  demo,
  brandName,
  phone,
  onClose,
}: {
  checkout: Checkout
  demo: boolean
  brandName: string
  phone?: string
  onClose: (paid: boolean) => void
}) {
  const [busy, setBusy] = useState<'pay' | 'fail' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [method, setMethod] = useState<'upi' | 'card' | 'netbanking'>('upi')

  function settle(status: string) {
    if (status === 'PAID') onClose(true)
    else if (status === 'REFUNDED') {
      setError('Someone else booked these dates a moment ago. Your payment is being refunded in full.')
    } else setError('The payment did not go through. No money was taken. Try again.')
  }

  async function complete(success: boolean) {
    setBusy(success ? 'pay' : 'fail')
    setError(null)
    try {
      const res = await demoCompletePayment(checkout.paymentReference, success)
      settle(res.status)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Payment failed')
    } finally {
      setBusy(null)
    }
  }

  /** If our check of the payment failed, the webhook may still credit it: look again for a few seconds. */
  async function waitForWebhook() {
    for (let i = 0; i < 6; i++) {
      await sleep(2500)
      const p = await getPayment(checkout.paymentReference).catch(() => null)
      if (p && p.status !== 'CREATED') return settle(p.status)
    }
    setError('We are still waiting to hear from the bank. If money was taken, this booking will confirm by itself or be refunded in full. Check My bookings in a few minutes.')
  }

  async function payLive() {
    setBusy('pay')
    setError(null)
    try {
      const [order] = await Promise.all([createGatewayOrder(checkout.paymentReference), loadRazorpay()])
      if (!window.Razorpay) throw new Error('Could not load the payment window.')
      const rzp = new window.Razorpay({
        key: order.keyId,
        order_id: order.orderId,
        amount: order.amountPaise,
        currency: order.currency,
        name: brandName,
        description: order.description,
        prefill: phone ? { contact: '+' + phone } : undefined,
        theme: { color: '#1f6f50' },
        handler: async (r: RazorpayResponse) => {
          setBusy('pay')
          try {
            const res = await confirmGatewayPayment(checkout.paymentReference, {
              orderId: r.razorpay_order_id,
              paymentId: r.razorpay_payment_id,
              signature: r.razorpay_signature,
            })
            settle(res.status)
          } catch {
            await waitForWebhook()
          } finally {
            setBusy(null)
          }
        },
        modal: { ondismiss: () => setBusy(null), confirm_close: true },
      })
      rzp.on('payment.failed', (r) => setError(r.error?.description ?? 'The payment did not go through. Try again.'))
      rzp.open()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Payment failed')
      setBusy(null)
    }
  }

  return (
    <Modal title="Checkout" onClose={() => onClose(false)}>
      <div className="checkout">
        <div className="checkout-amount">
          <span className="muted">{checkout.description}</span>
          <strong>{inr(checkout.amount)}</strong>
        </div>
        {demo && (
        <div className="segmented checkout-methods" role="radiogroup" aria-label="Payment method">
          {(
            [
              ['upi', 'UPI'],
              ['card', 'Card'],
              ['netbanking', 'Net banking'],
            ] as const
          ).map(([id, label]) => (
            <button key={id} type="button" role="radio" aria-checked={method === id} className={method === id ? 'active' : ''} onClick={() => setMethod(id)}>
              {label}
            </button>
          ))}
        </div>
        )}
        {demo ? (
          <p className="alert alert-info">
            <Icon name="info" size={16} /> Test checkout: no money moves. In the live version this opens Razorpay for {method === 'upi' ? 'UPI apps like GPay and PhonePe' : method === 'card' ? 'debit and credit cards' : 'net banking'}.
          </p>
        ) : (
          <p className="muted small">Pay securely with UPI (GPay, PhonePe, Paytm), cards or net banking through Razorpay.</p>
        )}
        {error && <p className="alert alert-error">{error}</p>}
        <button type="button" className="btn btn-brand btn-block btn-lg" disabled={busy !== null} onClick={() => (demo ? complete(true) : payLive())}>
          <Icon name="shield" size={18} /> {busy === 'pay' ? 'Paying…' : `Pay ${inr(checkout.amount)}`}
        </button>
        {demo && (
          <button type="button" className="btn btn-ghost btn-block" disabled={busy !== null} onClick={() => complete(false)}>
            Simulate a failed payment
          </button>
        )}
        <p className="muted small center">
          <Icon name="lock" size={14} /> Payments are encrypted. We never see your card or UPI PIN.
        </p>
      </div>
    </Modal>
  )
}
