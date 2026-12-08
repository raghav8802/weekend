import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { getAreas, searchProperties, type PublicProperty, type SearchFilter, type SearchSort } from '../api'
import { Icon, type IconName } from '../components/Icon'
import { PropertyCard } from '../components/PropertyCard'
import { areaSlug, todayInIndia } from '../format'
import { useTitle } from './InfoPages'

type Filter = 'all' | 'pool' | 'dayuse' | 'overnight' | 'big' | 'events'

const filters: { id: Filter; label: string; icon: IconName; api: SearchFilter }[] = [
  { id: 'all', label: 'All', icon: 'grid', api: 'ALL' },
  { id: 'pool', label: 'Pool', icon: 'pool', api: 'POOL' },
  { id: 'dayuse', label: 'Day-use', icon: 'sun', api: 'DAY_USE' },
  { id: 'overnight', label: 'Overnight', icon: 'moon', api: 'OVERNIGHT' },
  { id: 'big', label: '50+ guests', icon: 'users', api: 'BIG' },
  { id: 'events', label: 'Big events', icon: 'party', api: 'EVENTS' },
]

const sorts: { id: SearchSort; label: string }[] = [
  { id: 'RECOMMENDED', label: 'Recommended' },
  { id: 'PRICE_LOW', label: 'Price: low to high' },
  { id: 'PRICE_HIGH', label: 'Price: high to low' },
  { id: 'RATING', label: 'Top rated' },
]

export function SearchPage() {
  const [params, setParams] = useSearchParams()
  const [areas, setAreas] = useState<string[]>([])
  const [results, setResults] = useState<PublicProperty[] | null>(null)
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const { areaSlug: slugParam } = useParams()
  const navigate = useNavigate()
  // Area pages (/farmhouses-in/sohna-road) pick the area from the address once the area list is in.
  const areaFromPath = slugParam ? areas.find((a) => areaSlug(a) === slugParam) : undefined
  const waitingForArea = !!slugParam && areaFromPath === undefined && areas.length === 0
  const area = areaFromPath ?? params.get('area') ?? ''
  useTitle(area ? `Farmhouses in ${area}` : '')
  const date = params.get('date') ?? ''
  const guests = params.get('guests') ?? ''
  const nights = params.get('nights') ?? '1'
  const filter = (params.get('filter') as Filter) || 'all'
  const sort = (params.get('sort') as SearchSort) || 'RECOMMENDED'
  const apiFilter = (filters.find((x) => x.id === filter) ?? filters[0]).api

  useEffect(() => {
    getAreas().then(setAreas).catch(() => setAreas([]))
  }, [])

  const query = {
    area: area || undefined,
    date: date || undefined,
    guests: guests ? Number(guests) : undefined,
    nights: Number(nights) || 1,
    filter: apiFilter,
    sort,
  }

  useEffect(() => {
    if (waitingForArea) return
    let current = true
    setResults(null)
    setPage(1)
    searchProperties({ area: area || undefined, date: date || undefined, guests: guests ? Number(guests) : undefined,
      nights: Number(nights) || 1, filter: apiFilter, sort })
      .then((r) => {
        if (!current) return
        setResults(r.items)
        setTotal(r.total)
        setError(null)
      })
      .catch((e: Error) => current && setError(e.message))
    // Ignore a slower, older search that answers after a newer one.
    return () => {
      current = false
    }
  }, [area, date, guests, nights, apiFilter, sort, waitingForArea])

  async function loadMore() {
    setLoadingMore(true)
    try {
      const r = await searchProperties({ ...query, page: page + 1 })
      setResults((old) => {
        const seen = new Set((old ?? []).map((p) => p.slug))
        return [...(old ?? []), ...r.items.filter((p) => !seen.has(p.slug))]
      })
      setTotal(r.total)
      setPage(page + 1)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load more')
    } finally {
      setLoadingMore(false)
    }
  }

  const shown = results

  function pickSort(id: SearchSort) {
    const next = new URLSearchParams(params)
    if (id === 'RECOMMENDED') next.delete('sort')
    else next.set('sort', id)
    setParams(next, { replace: true })
  }

  function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const next = new URLSearchParams()
    for (const key of ['area', 'date', 'nights', 'guests']) {
      const v = String(form.get(key) ?? '').trim()
      if (v && !(key === 'nights' && v === '1')) next.set(key, v)
    }
    if (filter !== 'all') next.set('filter', filter)
    if (sort !== 'RECOMMENDED') next.set('sort', sort)
    const picked = next.get('area')
    if (picked) {
      next.delete('area')
      const q = next.toString()
      navigate(`/farmhouses-in/${areaSlug(picked)}${q ? `?${q}` : ''}`)
    } else if (slugParam) {
      const q = next.toString()
      navigate(`/${q ? `?${q}` : ''}`)
    } else {
      setParams(next)
    }
  }

  function pickFilter(id: Filter) {
    const next = new URLSearchParams(params)
    if (id === 'all') next.delete('filter')
    else next.set('filter', id)
    setParams(next, { replace: true })
  }

  // Carry the guest's date and group size onto the listing page.
  const carry = new URLSearchParams()
  if (date) carry.set('date', date)
  if (guests) carry.set('guests', guests)

  return (
    <>
      <section className="hero">
        <div className="container">
          {area && slugParam ? (
            <h1>Farmhouses in {area}</h1>
          ) : (
            <h1>
              Farmhouses near Delhi,
              <br /> for every celebration
            </h1>
          )}
          <p className="hero-sub">Day-outs, birthdays, New Year and weekend stays. Book with a money-back guarantee, or talk to the host directly.</p>

          <form className="searchbar" onSubmit={onSubmit}>
            <label className="sb-field">
              <span className="sb-label">Where</span>
              <select name="area" defaultValue={area} key={`area-${area}-${areas.length}`}>
                <option value="">All of Delhi NCR</option>
                {areas.map((a) => (
                  <option key={a} value={a}>
                    {a}
                  </option>
                ))}
              </select>
            </label>
            <label className="sb-field">
              <span className="sb-label">When</span>
              <input type="date" name="date" min={todayInIndia()} defaultValue={date} key={`date-${date}`} />
            </label>
            <label className="sb-field">
              <span className="sb-label">How long</span>
              <select name="nights" defaultValue={nights} key={`nights-${nights}`}>
                {[1, 2, 3, 4, 5, 6, 7].map((n) => (
                  <option key={n} value={n}>
                    {n === 1 ? 'Day or 1 night' : `${n} nights`}
                  </option>
                ))}
              </select>
            </label>
            <label className="sb-field">
              <span className="sb-label">Guests</span>
              <input
                type="number"
                name="guests"
                min={1}
                max={2000}
                placeholder="Add guests"
                defaultValue={guests}
                key={`guests-${guests}`}
              />
            </label>
            <button type="submit" className="sb-button" aria-label="Search">
              <Icon name="search" size={18} />
              <span>Search</span>
            </button>
          </form>
        </div>
      </section>

      <div className="filters-bar">
        <div className="container filters" role="tablist" aria-label="Filter farmhouses">
          {filters.map((f) => (
            <button
              key={f.id}
              type="button"
              role="tab"
              aria-selected={filter === f.id}
              className={`filter ${filter === f.id ? 'active' : ''}`}
              onClick={() => pickFilter(f.id)}
            >
              <Icon name={f.icon} size={22} />
              <span>{f.label}</span>
            </button>
          ))}
        </div>
      </div>

      <section className="container results">
        {error && <p className="alert alert-error">{error}</p>}
        {!error && shown === null && (
          <div className="grid">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="card skeleton">
                <div className="card-media" />
                <div className="sk-line" />
                <div className="sk-line short" />
              </div>
            ))}
          </div>
        )}
        {shown && shown.length === 0 && (
          <div className="empty">
            <Icon name="search" size={32} />
            <h2>No farmhouses match yet</h2>
            <p className="muted">Try another date, a smaller group, another filter or all areas.</p>
          </div>
        )}
        {shown && shown.length > 0 && (
          <>
            <div className="row space-between result-head">
              <p className="result-count">
                {total} {total === 1 ? 'farmhouse' : 'farmhouses'}
                {area ? ` in ${area}` : ' across Delhi NCR'}
                {date ? ' free on your dates' : ''}
              </p>
              <label className="sort-pick">
                <span className="muted small">Sort</span>
                <select value={sort} onChange={(e) => pickSort(e.target.value as SearchSort)}>
                  {sorts.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
                </select>
              </label>
            </div>
            <div className="grid">
              {shown.map((p) => (
                <PropertyCard key={p.slug} p={p} query={carry.toString()} />
              ))}
            </div>
            {shown.length < total && (
              <div className="load-more">
                <p className="muted small">Showing {shown.length} of {total}</p>
                <button type="button" className="btn btn-outline" disabled={loadingMore} onClick={loadMore}>
                  {loadingMore ? 'Loading…' : 'Show more farmhouses'}
                </button>
              </div>
            )}
          </>
        )}
      </section>

      {areas.length > 0 && (
        <section className="container area-links">
          <h2>Farmhouses by area</h2>
          <div className="chips">
            {areas.map((a) => (
              <Link key={a} className={`chip ${a === area ? 'active' : ''}`} to={`/farmhouses-in/${areaSlug(a)}`}>{a}</Link>
            ))}
          </div>
        </section>
      )}

      <section className="container trust">
        <div>
          <span className="trust-icon">
            <Icon name="shield" size={22} />
          </span>
          <h3>Visited and verified</h3>
          <p className="muted">Our team visits every farmhouse and checks the owner before it goes live.</p>
        </div>
        <div>
          <span className="trust-icon">
            <Icon name="chat" size={22} />
          </span>
          <h3>Talk to the host directly</h3>
          <p className="muted">WhatsApp or call the host in one tap. Agree the date, price and plan with them.</p>
        </div>
        <div>
          <span className="trust-icon">
            <Icon name="percent" size={22} />
          </span>
          <h3>Zero commission</h3>
          <p className="muted">We add nothing to the price. You pay the host’s own rate.</p>
        </div>
      </section>
    </>
  )
}
