// Load test for the public site: people browsing search pages, area pages and farmhouses, and asking for quotes.
// Run against STAGING (never the live site):
//   k6 run -e BASE=https://weekend-staging.onrender.com loadtest/k6-browse.js
// It ramps to 300 people browsing at once and fails if more than 1% of requests fail or the slowest 5%
// take longer than 800 ms.
import http from 'k6/http'
import { check, sleep } from 'k6'

const BASE = __ENV.BASE || 'http://localhost:8080'

export const options = {
  stages: [
    { duration: '1m', target: 50 },
    { duration: '3m', target: 300 },
    { duration: '2m', target: 300 },
    { duration: '1m', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<800'],
  },
}

export function setup() {
  const res = http.get(`${BASE}/api/properties`)
  const slugs = res.json('items').map((p) => p.slug)
  if (slugs.length === 0) throw new Error('No live farmhouses on this site to browse')
  return { slugs, areas: http.get(`${BASE}/api/areas`).json() }
}

function day(offset) {
  const d = new Date(Date.now() + offset * 864e5)
  return d.toISOString().slice(0, 10)
}

export default function ({ slugs, areas }) {
  const page = 1 + Math.floor(Math.random() * 2)
  check(http.get(`${BASE}/api/properties?page=${page}&sort=${Math.random() < 0.5 ? 'RECOMMENDED' : 'PRICE_LOW'}`), {
    'search ok': (r) => r.status === 200,
  })
  if (areas.length) {
    const area = areas[Math.floor(Math.random() * areas.length)]
    http.get(`${BASE}/api/properties?area=${encodeURIComponent(area)}&date=${day(10 + Math.floor(Math.random() * 30))}`)
  }
  sleep(1 + Math.random() * 2)

  const slug = slugs[Math.floor(Math.random() * slugs.length)]
  check(http.get(`${BASE}/farmhouse/${slug}`), { 'listing page ok': (r) => r.status === 200 })
  http.get(`${BASE}/api/properties/${slug}`)
  http.get(`${BASE}/api/properties/${slug}/reviews`)
  http.get(`${BASE}/api/properties/${slug}/blocked-dates?from=${day(0)}&to=${day(90)}`)
  http.get(`${BASE}/api/properties/${slug}/prices?from=${day(0)}&to=${day(60)}`)
  sleep(2 + Math.random() * 3)
}
