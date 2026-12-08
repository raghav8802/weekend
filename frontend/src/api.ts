// Typed calls to the Spring Boot API. Shapes mirror the Java records.

export type SlotType = 'DAY_USE' | 'NIGHT' | 'EVENT'
export type Channel = 'WHATSAPP' | 'CALL'
export type LeadStatus = 'NEW' | 'BOOKED' | 'NOT_BOOKED'
export type PropertyStatus = 'PENDING' | 'LIVE' | 'PAUSED'

export interface PublicProperty {
  slug: string
  name: string
  area: string
  description: string
  houseRules: string
  maxGuests: number
  bedrooms: number
  hasPool: boolean
  amenities: string[]
  photoUrls: string[]
  dayUsePriceMin?: number
  dayUsePriceMax?: number
  nightPriceMin?: number
  nightPriceMax?: number
  /** The price covers up to this many guests; each extra guest costs extraGuestPrice per day or night. */
  baseGuests?: number
  extraGuestPrice?: number
  instantBook: boolean
  securityDeposit?: number
  hostFirstName: string
  verified: boolean
  featured: boolean
  demo: boolean
  /** Average stars, to one decimal; missing until the first review. */
  rating?: number
  reviewCount: number
}

export interface PublicReview {
  guestFirstName: string
  stayedIn: string
  rating: number
  body: string
  hostReply?: string
}

export interface ReviewView {
  bookingReference: string
  guestName: string
  rating: number
  body: string
  hostReply?: string
  hidden: boolean
  stayedOn: string
  createdAt: string
  propertyName: string
}

export type Plan = 'NONE' | 'FOUNDING' | 'MONTHLY' | 'YEARLY'

export interface AdminProperty extends Omit<PublicProperty, 'hostFirstName' | 'verified' | 'featured' | 'demo' | 'rating' | 'reviewCount'> {
  id: string
  address: string
  latitude?: number
  longitude?: number
  hostName: string
  hostPhone: string
  status: PropertyStatus
  verifiedAt?: string
  createdAt: string
  plan: Plan
  planUntil?: string
  boostedUntil?: string
  demo: boolean
}

export type PropertyForm = Omit<
  AdminProperty,
  'id' | 'slug' | 'status' | 'verifiedAt' | 'createdAt' | 'plan' | 'planUntil' | 'boostedUntil' | 'demo'
>

export interface Lead {
  id: string
  propertyId: string
  reference: string
  guestName: string
  eventDate: string
  nights: number
  guests: number
  slotType: SlotType
  channel: Channel
  status: LeadStatus
  createdAt: string
}

export interface LeadRequest {
  guestName: string
  eventDate: string
  nights?: number
  guests: number
  slotType: SlotType
  channel: Channel
}

export interface Allowance {
  freeLimit: number
  freeUsed: number
  credits: number
  passUntil?: string
  nextFreeOn?: string
  packSize: number
  packPrice: number
  passPrice: number
}

export interface LeadResponse {
  reference: string
  contactUrl?: string
  message: string
  hostPhone?: string
  demo: boolean
  charge: 'FREE' | 'REPEAT' | 'CREDIT' | 'PASS'
  allowance: Allowance
}

export interface HostBlock {
  id: string
  fromDate: string
  toDate: string
  source: 'HOST_BLOCKED' | 'DIRECT_CONFIRMED' | 'PLATFORM_BOOKING'
  note?: string
}

export type AddonUnit = 'FLAT' | 'PER_GUEST'

export interface Addon {
  id: string
  name: string
  description: string
  price: number
  unit: AddonUnit
  active?: boolean
}

export type BookingSlot = 'DAY_USE' | 'NIGHT'
export type BookingStatus = 'REQUESTED' | 'DECLINED' | 'PENDING_PAYMENT' | 'CONFIRMED' | 'CANCELLED'

export interface BookingLine {
  addonId: string
  name: string
  unit: AddonUnit
  unitPrice: number
  quantity: number
  amount: number
}

export interface RentUnit {
  day: string
  price: number
  label: string
}

export interface DayRate {
  day: string
  dayUse?: number
  night?: number
  label: string
}

export interface SpecialPrice {
  day: string
  label: string
  dayUsePrice?: number
  nightPrice?: number
}

export interface Quote {
  days: RentUnit[]
  units: number
  extraGuests: number
  extraGuestCharge: number
  rent: number
  addons: BookingLine[]
  addonsTotal: number
  fee: number
  feeGst: number
  deposit: number
  total: number
  fullRefundUntil: string
  halfRefundUntil: string
  available: boolean
  instantBook: boolean
  /** Fee + 30% of the stay, when the stay is far enough away to pay the rest later. */
  advanceAmount?: number
  balanceDueOn?: string
}

export interface QuoteRequest {
  slotType: BookingSlot
  startDate: string
  nights?: number
  guests: number
  addons?: { addonId: string; quantity?: number }[]
}

export interface Booking {
  reference: string
  status: BookingStatus
  propertySlug: string
  propertyName: string
  propertyArea: string
  photoUrl?: string
  slotType: BookingSlot
  startDate: string
  endDate: string
  nights: number
  guests: number
  rent: number
  addons: BookingLine[]
  addonsTotal: number
  fee?: number
  feeGst?: number
  total?: number
  addonCommission?: number
  payoutAmount: number
  payoutStatus?: 'NONE' | 'PENDING' | 'PAID'
  guestName: string
  guestPhone?: string
  hostFirstName: string
  hostPhone?: string
  demo: boolean
  cancelledBy?: 'GUEST' | 'HOST' | 'TEAM' | 'SYSTEM'
  cancelReason?: string
  refundAmount: number
  refundIfCancelledNow?: number
  fullRefundUntil: string
  halfRefundUntil: string
  pendingPayment?: 'retry' | 'balance'
  createdAt: string
  deposit: number
  depositStatus: 'NONE' | 'HELD' | 'CLAIMED' | 'RETURNED' | 'KEPT'
  depositKept: number
  depositClaim?: string
  payPlan: 'FULL' | 'PART'
  amountPaid: number
  balanceDue: number
  balanceDueOn?: string
  requestExpiresAt?: string
  guestNote?: string
  canClaimDeposit: boolean
  myRating?: number
  canReview: boolean
}

export interface Started {
  reference: string
  /** Missing for a request: nothing to pay until the host accepts. */
  paymentReference?: string
  amount: number
  requested: boolean
}

export interface Checkout {
  paymentReference: string
  amount: number
  description: string
}

export interface PaymentView {
  reference: string
  purpose: 'BOOKING' | 'CONTACT_PACK' | 'PLANNER_PASS' | 'SUBSCRIPTION' | 'BOOST'
  amount: number
  gst: number
  status: 'CREATED' | 'PAID' | 'FAILED' | 'REFUNDED' | 'PARTLY_REFUNDED'
  demo: boolean
  description: string
}

export interface HostPlan {
  plan: Plan
  planUntil?: string
  listed: boolean
  boostedUntil?: string
  monthlyPrice: number
  yearlyPrice: number
  boostPerWeek: number
  addonCommissionPercent: number
}

export interface HostView {
  property: PublicProperty
  status: PropertyStatus
  summary: { total: number; booked: number; lastThirtyDays: number }
  leads: Lead[]
  blocks: HostBlock[]
  plan: HostPlan
  addons: Addon[]
  bookings: Booking[]
  earnings: { bookings: number; upcoming: number; payoutPending: number; paidOut: number }
  billing: { reference: string; purpose: 'SUBSCRIPTION' | 'BOOST'; detail: string; amount: number; paidAt: string }[]
  reviews: ReviewView[]
}

export interface Me {
  phone: string
  name?: string
  contacts: Allowance
  hosting: number
  /** Set when this number is on the team. */
  teamRole?: StaffRole
}

export interface GuestContact {
  reference: string
  propertyName: string
  propertySlug: string
  hostFirstName: string
  hostPhone?: string
  demo: boolean
  eventDate: string
  nights: number
  guests: number
  slotType: SlotType
  channel: Channel
  charge: string
  createdAt: string
}

export interface Hosting {
  id: string
  name: string
  area: string
  slug: string
  status: PropertyStatus
}

export interface Pricing {
  freeContactsPerMonth: number
  contactPackSize: number
  contactPackPrice: number
  plannerPassPrice: number
  protectionFeePercent: number
  protectionFeeMin: number
  gstPercent: number
  addonCommissionPercent: number
  planMonthly: number
  planYearly: number
  boostPerWeek: number
  foundingSlots: number
}

export interface SiteConfig {
  brandName: string
  pricing: Pricing
  demo: { otpOnScreen: boolean; payments: boolean }
  services: {
    turnstileSiteKey?: string
    /** Set when real Razorpay payments are on. */
    razorpayKeyId?: string
    photoUpload: boolean
    gaMeasurementId?: string
    sentryDsn?: string
    environment: string
  }
  business: {
    companyName?: string
    companyAddress?: string
    supportPhone?: string
    supportEmail?: string
    grievanceOfficer?: string
    gstin?: string
    siteUrl: string
  }
}

export interface GuestSummary {
  id: string
  phone: string
  name?: string
  contactCredits: number
  unlimitedUntil?: string
  contacts: number
  bookings: number
  createdAt: string
}

export interface RevenueStream {
  key: string
  label: string
  count: number
  gross: number
  gst: number
  net: number
}

export interface RevenuePeriod {
  label: string
  streams: RevenueStream[]
  gross: number
  gst: number
  net: number
}

export interface RefundIssue {
  id: string
  paymentReference: string
  gatewayPaymentId?: string
  amount: number
  status: 'PENDING' | 'SENT' | 'FAILED'
  attempts: number
  lastError?: string
  createdAt: string
}

export interface Revenue {
  thisMonth: RevenuePeriod
  allTime: RevenuePeriod
  bookingValue: number
  payoutsPending: number
  payoutsPaid: number
  refunds: number
  liveListings: number
  foundingListings: number
  paidListings: number
  boosted: number
  guests: number
  contactsThisMonth: number
  refundIssues: RefundIssue[]
}

export interface HostApplication {
  id: string
  name: string
  phone: string
  farmhouseName: string
  area: string
  maxGuests?: number
  message?: string
  status: 'NEW' | 'CONTACTED' | 'LISTED' | 'REJECTED'
  createdAt: string
}

export class ApiError extends Error {
  status: number
  fields?: Record<string, string>
  /** Machine-readable reason, e.g. CAPTCHA_REQUIRED. */
  code?: string

  constructor(status: number, message: string, fields?: Record<string, string>, code?: string) {
    super(message)
    this.status = status
    this.fields = fields
    this.code = code
  }
}

// The login is an httpOnly cookie sent by the browser. Changes also carry X-Requested-With, which the server
// requires with the cookie so other websites can't act as the visitor.
const BASE_HEADERS = { 'X-Requested-With': 'weekend' }

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = { ...BASE_HEADERS, Accept: 'application/json' }
  if (init.body) headers['Content-Type'] = 'application/json'
  const res = await fetch(path, {
    ...init,
    credentials: 'same-origin',
    headers: { ...headers, ...(init.headers as object) },
  })
  if (!res.ok) {
    let message = 'Something went wrong. Please try again.'
    let fields: Record<string, string> | undefined
    let code: string | undefined
    try {
      const body = await res.json()
      message = body.error ?? message
      fields = body.fields
      code = body.code
    } catch {
      // Not JSON: keep the generic message.
    }
    throw new ApiError(res.status, message, fields, code)
  }
  if (res.status === 204) return undefined as T
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

const post = (body: unknown): RequestInit => ({ method: 'POST', body: JSON.stringify(body) })

/** Downloads a file (PDF or CSV) that needs the login header, then saves it in the browser. */
export async function download(path: string, fileName: string): Promise<void> {
  const res = await fetch(path, { headers: BASE_HEADERS, credentials: 'same-origin' })
  if (!res.ok) {
    let message = 'Could not download the file.'
    try {
      message = (await res.json()).error ?? message
    } catch {
      // keep the generic message
    }
    throw new ApiError(res.status, message)
  }
  const url = URL.createObjectURL(await res.blob())
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10_000)
}

export interface InvoiceSummary {
  id: string
  number: string
  description: string
  taxable: number
  gst: number
  total: number
  issuedAt: string
}
export interface UploadSignature {
  uploadUrl: string
  apiKey: string
  timestamp: number
  folder: string
  allowedFormats: string
  signature: string
}
export const signTeamUpload = (propertyId?: string) =>
  request<UploadSignature>('/api/admin/uploads/sign', post({ propertyId }))
export const signHostUpload = (token: string) =>
  request<UploadSignature>(`/api/host/${encodeURIComponent(token)}/uploads/sign`, post({}))
export const saveHostPhotos = (token: string, photoUrls: string[]) =>
  request<string[]>(`/api/host/${encodeURIComponent(token)}/photos`, { method: 'PUT', body: JSON.stringify({ photoUrls }) })

/** Sends one photo straight to Cloudinary with a signature from our server. Returns its https link. */
export async function uploadPhoto(file: File, sig: UploadSignature): Promise<string> {
  const form = new FormData()
  form.append('file', file)
  form.append('api_key', sig.apiKey)
  form.append('timestamp', String(sig.timestamp))
  form.append('folder', sig.folder)
  form.append('allowed_formats', sig.allowedFormats)
  form.append('signature', sig.signature)
  const res = await fetch(sig.uploadUrl, { method: 'POST', body: form })
  const body = await res.json().catch(() => ({}))
  if (!res.ok || !body.secure_url) throw new Error(body.error?.message ?? `Could not upload ${file.name}`)
  return body.secure_url as string
}

export const getMyInvoices = () => request<InvoiceSummary[]>('/api/me/invoices')
export const getHostInvoices = (token: string) =>
  request<InvoiceSummary[]>(`/api/host/${encodeURIComponent(token)}/invoices`)

// --- guests ---

export interface SearchParams {
  area?: string
  guests?: number
  date?: string
  nights?: number
  filter?: SearchFilter
  sort?: SearchSort
  page?: number
}

export type SearchFilter = 'ALL' | 'POOL' | 'DAY_USE' | 'OVERNIGHT' | 'BIG' | 'EVENTS'
export type SearchSort = 'RECOMMENDED' | 'PRICE_LOW' | 'PRICE_HIGH' | 'RATING'

export interface SearchResults {
  items: PublicProperty[]
  total: number
  page: number
  pageSize: number
}

export function searchProperties(p: SearchParams) {
  const q = new URLSearchParams()
  if (p.area) q.set('area', p.area)
  if (p.guests) q.set('guests', String(p.guests))
  if (p.date) q.set('date', p.date)
  if (p.date && p.nights && p.nights > 1) q.set('nights', String(p.nights))
  if (p.filter && p.filter !== 'ALL') q.set('filter', p.filter)
  if (p.sort && p.sort !== 'RECOMMENDED') q.set('sort', p.sort)
  if (p.page && p.page > 1) q.set('page', String(p.page))
  return request<SearchResults>(`/api/properties?${q}`)
}

export const getAreas = () => request<string[]>('/api/areas')
export const getProperty = (slug: string) => request<PublicProperty>(`/api/properties/${encodeURIComponent(slug)}`)

export const getBlockedDates = (slug: string, from: string, to: string) =>
  request<string[]>(`/api/properties/${encodeURIComponent(slug)}/blocked-dates?from=${from}&to=${to}`)

export const createLead = (slug: string, body: LeadRequest) =>
  request<LeadResponse>(`/api/properties/${encodeURIComponent(slug)}/leads`, post(body))

export const getAddons = (slug: string) => request<Addon[]>(`/api/properties/${encodeURIComponent(slug)}/addons`)
export const getPrices = (slug: string, from: string, to: string) =>
  request<DayRate[]>(`/api/properties/${encodeURIComponent(slug)}/prices?from=${from}&to=${to}`)
export const getQuote = (slug: string, body: QuoteRequest) =>
  request<Quote>(`/api/properties/${encodeURIComponent(slug)}/quote`, post(body))
export const startBooking = (slug: string, guestName: string, stay: QuoteRequest, note?: string, payPart?: boolean) =>
  request<Started>(`/api/properties/${encodeURIComponent(slug)}/bookings`, post({ guestName, stay, note, payPart }))
export const getBooking = (ref: string) => request<Booking>(`/api/bookings/${encodeURIComponent(ref)}`)
export const retryBookingPayment = (ref: string) =>
  request<Started>(`/api/bookings/${encodeURIComponent(ref)}/pay`, { method: 'POST' })
export const getReviews = (slug: string, page = 0) =>
  request<PublicReview[]>(`/api/properties/${encodeURIComponent(slug)}/reviews?page=${page}`)
export const writeReview = (ref: string, rating: number, body: string) =>
  request<void>(`/api/bookings/${encodeURIComponent(ref)}/review`, post({ rating, body }))
export const cancelBooking = (ref: string) =>
  request<Booking>(`/api/bookings/${encodeURIComponent(ref)}/cancel`, { method: 'POST' })

export const getConfig = () => request<SiteConfig>('/api/config')
export const applyAsHost = (body: {
  name: string
  phone: string
  farmhouseName: string
  area: string
  maxGuests?: number
  message?: string
}) => request<void>('/api/host-applications', post(body))

// --- payments ---

export const getPayment = (ref: string) => request<PaymentView>(`/api/payments/${encodeURIComponent(ref)}`)
export interface GatewayOrder {
  keyId: string
  orderId: string
  amountPaise: number
  currency: string
  description: string
}
export const createGatewayOrder = (ref: string) =>
  request<GatewayOrder>(`/api/payments/${encodeURIComponent(ref)}/order`, post({}))
export const confirmGatewayPayment = (ref: string, body: { orderId: string; paymentId: string; signature: string }) =>
  request<PaymentView>(`/api/payments/${encodeURIComponent(ref)}/confirm`, post(body))
export const demoCompletePayment = (ref: string, success: boolean) =>
  request<PaymentView>(`/api/payments/${encodeURIComponent(ref)}/demo-complete`, post({ success }))

// --- guest account ---

export const sendLoginCode = (phone: string, captchaToken?: string) =>
  request<{ phone: string; demoCode?: string }>('/api/auth/code', post({ phone, captchaToken }))
export const verifyLoginCode = (phone: string, code: string) =>
  request<{ me: Me }>('/api/auth/verify', post({ phone, code }))
export const logoutSession = () => request<void>('/api/auth/logout', { method: 'POST' })
export const logoutAllSessions = () => request<void>('/api/auth/logout-all', { method: 'POST' })
export const getMe = () => request<Me>('/api/me')
export const renameMe = (name: string) => request<Me>('/api/me', { method: 'PUT', body: JSON.stringify({ name }) })
export const getMyContacts = () => request<GuestContact[]>('/api/me/contacts')
export const getMyBookings = () => request<Booking[]>('/api/me/bookings')
export const getMyHosting = () => request<Hosting[]>('/api/me/hosting')
export const buyContactPack = () => request<Checkout>('/api/me/contact-pack', { method: 'POST' })
export const buyPlannerPass = () => request<Checkout>('/api/me/planner-pass', { method: 'POST' })

// --- hosts (secret link) ---

const hostPath = (propertyId: string) => `/api/host/${encodeURIComponent(propertyId)}`

export const getHostView = (token: string) => request<HostView>(hostPath(token))

export const blockDates = (token: string, fromDate: string, toDate: string, note?: string) =>
  request<HostBlock>(`${hostPath(token)}/blocks`, post({ fromDate, toDate, note }))

export const unblock = (token: string, blockId: string) =>
  request<void>(`${hostPath(token)}/blocks/${blockId}`, { method: 'DELETE' })

export const setLeadOutcome = (token: string, leadId: string, status: 'BOOKED' | 'NOT_BOOKED') =>
  request<{ lead: Lead; datesBlocked: boolean; datesAlreadyBlocked: boolean }>(
    `${hostPath(token)}/leads/${leadId}/outcome`,
    post({ status }),
  )

export const addAddon = (token: string, a: Omit<Addon, 'id'>) => request<Addon>(`${hostPath(token)}/addons`, post(a))
export const updateAddon = (token: string, id: string, a: Omit<Addon, 'id'>) =>
  request<Addon>(`${hostPath(token)}/addons/${id}`, { method: 'PUT', body: JSON.stringify(a) })
export const deleteAddon = (token: string, id: string) =>
  request<void>(`${hostPath(token)}/addons/${id}`, { method: 'DELETE' })
export const hostSpecialPrices = (token: string) => request<SpecialPrice[]>(`${hostPath(token)}/special-prices`)
export const hostSaveSpecialPrice = (token: string, sp: SpecialPrice) =>
  request<SpecialPrice[]>(`${hostPath(token)}/special-prices`, { method: 'PUT', body: JSON.stringify(sp) })
export const hostDeleteSpecialPrice = (token: string, day: string) =>
  request<SpecialPrice[]>(`${hostPath(token)}/special-prices/${day}`, { method: 'DELETE' })
export const buyHostPlan = (token: string, plan: 'MONTHLY' | 'YEARLY') =>
  request<Checkout>(`${hostPath(token)}/plan`, post({ plan }))
export const buyBoost = (token: string, weeks: number) => request<Checkout>(`${hostPath(token)}/boost`, post({ weeks }))
export const hostAcceptBooking = (token: string, ref: string) =>
  request<Booking>(`${hostPath(token)}/bookings/${encodeURIComponent(ref)}/accept`, post({}))
export const hostDeclineBooking = (token: string, ref: string, reason: string) =>
  request<Booking>(`${hostPath(token)}/bookings/${encodeURIComponent(ref)}/decline`, post({ reason }))
export const hostClaimDeposit = (token: string, ref: string, amount: number, reason: string) =>
  request<Booking>(`${hostPath(token)}/bookings/${encodeURIComponent(ref)}/deposit-claim`, post({ amount, reason }))
export const hostReplyReview = (token: string, ref: string, reply: string) =>
  request<void>(`${hostPath(token)}/reviews/${encodeURIComponent(ref)}/reply`, post({ reply }))
export const hostCancelBooking = (token: string, ref: string, reason: string) =>
  request<Booking>(`${hostPath(token)}/bookings/${encodeURIComponent(ref)}/cancel`, post({ reason }))

// --- team (login) ---

export type StaffRole = 'OWNER' | 'MANAGER' | 'SUPPORT'
export interface StaffMe {
  phone: string
  name: string
  role: StaffRole
}
export interface StaffMember extends StaffMe {
  active: boolean
  createdAt?: string
  createdBy?: string
}
export interface AuditEntry {
  id: number
  at: string
  staffPhone: string
  staffName: string
  action: string
  status: number
  detail?: string
  ip?: string
}
export const adminMe = () => request<StaffMe>('/api/admin/me')
export const adminStaff = () => request<StaffMember[]>('/api/admin/staff')
export const adminSaveStaff = (m: { phone: string; name: string; role: StaffRole; active: boolean }) =>
  request<StaffMember>('/api/admin/staff', post(m))
export const adminAudit = (q?: string, before?: number) => {
  const p = new URLSearchParams()
  if (q) p.set('q', q)
  if (before) p.set('before', String(before))
  return request<AuditEntry[]>(`/api/admin/audit?${p}`)
}
export const adminList = () => request<AdminProperty[]>('/api/admin/properties')
export const adminCreate = (form: PropertyForm) =>
  request<AdminProperty>('/api/admin/properties', post(form))
export const adminUpdate = (id: string, form: PropertyForm) =>
  request<AdminProperty>(`/api/admin/properties/${id}`, { method: 'PUT', body: JSON.stringify(form) })
export const adminSetStatus = (id: string, status: PropertyStatus) =>
  request<AdminProperty>(`/api/admin/properties/${id}/status`, post({ status }))
export const adminSpecialPrices = (id: string) =>
  request<SpecialPrice[]>(`/api/admin/properties/${id}/special-prices`)
export const adminSaveSpecialPrice = (id: string, sp: SpecialPrice) =>
  request<SpecialPrice[]>(`/api/admin/properties/${id}/special-prices`, { method: 'PUT', body: JSON.stringify(sp) })
export const adminDeleteSpecialPrice = (id: string, day: string) =>
  request<SpecialPrice[]>(`/api/admin/properties/${id}/special-prices/${day}`, { method: 'DELETE' })
/** Team list filters: search text and, for "load more", the createdAt of the last row shown. */
export interface ListQuery {
  q?: string
  status?: string
  before?: string
}
const listQuery = (l: ListQuery = {}) => {
  const p = new URLSearchParams()
  if (l.q) p.set('q', l.q)
  if (l.status) p.set('status', l.status)
  if (l.before) p.set('before', l.before)
  const s = p.toString()
  return s ? `?${s}` : ''
}
/** Rows the server sends per page on the team lists. */
export const ADMIN_PAGE = 200
export const adminLeads = (l?: ListQuery) => request<Lead[]>(`/api/admin/leads${listQuery(l)}`)
export const adminBookings = (l?: ListQuery) => request<Booking[]>(`/api/admin/bookings${listQuery(l)}`)
export const adminCsvPath = (list: 'bookings' | 'leads' | 'guests', l?: ListQuery) =>
  `/api/admin/${list}.csv${listQuery({ q: l?.q, status: l?.status })}`
export const adminRefund = (ref: string, reason: string) =>
  request<Booking>(`/api/admin/bookings/${encodeURIComponent(ref)}/refund`, post({ reason }))
export const adminSettleDeposit = (ref: string, keep: number) =>
  request<Booking>(`/api/admin/bookings/${encodeURIComponent(ref)}/deposit`, post({ keep }))
export const adminReviews = () => request<ReviewView[]>('/api/admin/reviews')
export const adminHideReview = (ref: string, hidden: boolean) =>
  request<void>(`/api/admin/reviews/${encodeURIComponent(ref)}/hidden`, post({ hidden }))
export const adminPayoutPaid = (ref: string) =>
  request<Booking>(`/api/admin/bookings/${encodeURIComponent(ref)}/payout-paid`, { method: 'POST' })
export const adminGuests = (l?: ListQuery) => request<GuestSummary[]>(`/api/admin/guests${listQuery(l)}`)
export const adminRevenue = () => request<Revenue>('/api/admin/revenue')
export const adminRefundDone = (id: string) =>
  request<void>(`/api/admin/refunds/${id}/done`, post({}))
export const adminApplications = () => request<HostApplication[]>('/api/admin/applications')
export const adminApplicationStatus = (id: string, status: HostApplication['status']) =>
  request<void>(`/api/admin/applications/${id}/status`, post({ status }))
export const adminSetPlan = (id: string, plan: Plan) =>
  request<AdminProperty>(`/api/admin/properties/${id}/plan`, post({ plan }))
