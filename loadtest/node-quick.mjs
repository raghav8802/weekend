// Quick local load check with no extra tools: N parallel "visitors" for D seconds against a local server.
//   node loadtest/node-quick.mjs http://localhost:8080 100 60
const [base = 'http://localhost:8080', visitors = '100', seconds = '60'] = process.argv.slice(2)
const end = Date.now() + Number(seconds) * 1000
const times = []
let failed = 0

const day = (n) => new Date(Date.now() + n * 864e5).toISOString().slice(0, 10)
const { items } = await (await fetch(`${base}/api/properties`)).json()
const slugs = items.map((p) => p.slug)

async function hit(path) {
  const t = performance.now()
  try {
    const r = await fetch(base + path)
    await r.arrayBuffer()
    if (!r.ok) failed++
  } catch {
    failed++
  }
  times.push(performance.now() - t)
}

async function visitor() {
  while (Date.now() < end) {
    const slug = slugs[Math.floor(Math.random() * slugs.length)]
    await hit(`/api/properties?page=${1 + Math.floor(Math.random() * 2)}`)
    await hit(`/api/properties?date=${day(10 + Math.floor(Math.random() * 30))}`)
    await hit(`/farmhouse/${slug}`)
    await hit(`/api/properties/${slug}`)
    await hit(`/api/properties/${slug}/blocked-dates?from=${day(0)}&to=${day(90)}`)
    await hit(`/api/properties/${slug}/prices?from=${day(0)}&to=${day(60)}`)
  }
}

await Promise.all(Array.from({ length: Number(visitors) }, visitor))
times.sort((a, b) => a - b)
const pct = (p) => times[Math.min(times.length - 1, Math.floor((p / 100) * times.length))].toFixed(0)
console.log(JSON.stringify({
  requests: times.length,
  perSecond: Math.round(times.length / Number(seconds)),
  failed,
  p50ms: pct(50), p95ms: pct(95), p99ms: pct(99),
}))
