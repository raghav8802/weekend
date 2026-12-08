import { useEffect, useState } from 'react'
import type { SpecialPrice } from '../api'
import { inr, prettyDate, todayInIndia } from '../format'

/** Prices for particular dates (New Year's Eve, Holi...). Used by hosts and by the team. */
export function SpecialPrices({
  dayUse,
  night,
  load,
  save,
  remove,
}: {
  dayUse: boolean
  night: boolean
  load: () => Promise<SpecialPrice[]>
  save: (sp: SpecialPrice) => Promise<SpecialPrice[]>
  remove: (day: string) => Promise<SpecialPrice[]>
}) {
  const [list, setList] = useState<SpecialPrice[] | null>(null)
  const [day, setDay] = useState('')
  const [label, setLabel] = useState('')
  const [dayPrice, setDayPrice] = useState('')
  const [nightPrice, setNightPrice] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    load().then(setList).catch((e: Error) => setError(e.message))
  }, [load])

  async function add(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    try {
      setList(
        await save({
          day,
          label: label.trim(),
          dayUsePrice: dayPrice ? Number(dayPrice) : undefined,
          nightPrice: nightPrice ? Number(nightPrice) : undefined,
        }),
      )
      setDay('')
      setLabel('')
      setDayPrice('')
      setNightPrice('')
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save')
    }
  }

  return (
    <div className="special-prices">
      <p className="muted small">
        A special price replaces the weekday or weekend price on that date. Set New Year’s Eve, Holi and long weekends early: guests book them weeks ahead.
      </p>
      <form className="special-form" onSubmit={add}>
        <label className="field">
          <span>Date</span>
          <input type="date" min={todayInIndia()} value={day} onChange={(e) => setDay(e.target.value)} required />
        </label>
        <label className="field">
          <span>Name (optional)</span>
          <input value={label} maxLength={60} placeholder="New Year’s Eve" onChange={(e) => setLabel(e.target.value)} />
        </label>
        {dayUse && (
          <label className="field">
            <span>Day-use ₹</span>
            <input type="number" min={1} value={dayPrice} onChange={(e) => setDayPrice(e.target.value)} />
          </label>
        )}
        {night && (
          <label className="field">
            <span>Night ₹</span>
            <input type="number" min={1} value={nightPrice} onChange={(e) => setNightPrice(e.target.value)} />
          </label>
        )}
        <button type="submit" className="btn btn-dark">Save price</button>
      </form>
      {error && <p className="alert alert-error">{error}</p>}
      {list && list.length > 0 && (
        <ul className="list special-list">
          {list.map((sp) => (
            <li key={sp.day}>
              <span>
                <strong>{prettyDate(sp.day)}</strong>
                {sp.label && <span className="muted"> · {sp.label}</span>}
              </span>
              <span>
                {sp.dayUsePrice != null && <>day-use {inr(sp.dayUsePrice)} </>}
                {sp.nightPrice != null && <>night {inr(sp.nightPrice)}</>}
              </span>
              <button type="button" className="link-btn" onClick={() => remove(sp.day).then(setList)}>
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}
      {list && list.length === 0 && <p className="muted small">No special prices yet.</p>}
    </div>
  )
}
