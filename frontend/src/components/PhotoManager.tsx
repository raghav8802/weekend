import { useRef, useState } from 'react'
import { uploadPhoto, type UploadSignature } from '../api'
import { photo } from '../format'
import { Icon } from './Icon'

const MAX_MB = 15
const MAX_PHOTOS = 30

/**
 * Upload, reorder and remove a listing's photos. The first photo is the cover.
 * allowLinks lets the team paste https links too (for photos hosted elsewhere).
 */
export function PhotoManager({
  urls,
  onChange,
  sign,
  uploadEnabled,
  allowLinks = false,
}: {
  urls: string[]
  onChange: (urls: string[]) => void
  sign: () => Promise<UploadSignature>
  uploadEnabled: boolean
  allowLinks?: boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [link, setLink] = useState('')

  async function upload(files: FileList | null) {
    if (!files || files.length === 0) return
    setError(null)
    const list = Array.from(files).slice(0, MAX_PHOTOS - urls.length)
    const tooBig = list.find((f) => f.size > MAX_MB * 1024 * 1024)
    if (tooBig) {
      setError(`${tooBig.name} is over ${MAX_MB} MB. Choose a smaller photo.`)
      return
    }
    let current = urls
    try {
      const sig = await sign()
      for (let i = 0; i < list.length; i++) {
        setBusy(`Uploading ${i + 1} of ${list.length}…`)
        const url = await uploadPhoto(list[i], sig)
        current = [...current, url]
        onChange(current)
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Upload failed')
    } finally {
      setBusy(null)
      if (input.current) input.current.value = ''
    }
  }

  function move(i: number, to: number) {
    const next = [...urls]
    const [x] = next.splice(i, 1)
    next.splice(to, 0, x)
    onChange(next)
  }

  function addLink() {
    const u = link.trim()
    if (!u.startsWith('https://')) {
      setError('Photo links must start with https://')
      return
    }
    onChange([...urls, u])
    setLink('')
    setError(null)
  }

  return (
    <div className="photo-manager">
      <ul className="photo-grid">
        {urls.map((u, i) => (
          <li key={u} className={i === 0 ? 'cover' : ''}>
            <img src={photo(u, 400)} alt={`Photo ${i + 1}`} loading="lazy" />
            {i === 0 && <span className="tag">Cover</span>}
            <div className="photo-actions">
              <button type="button" aria-label="Move left" disabled={i === 0} onClick={() => move(i, i - 1)}><Icon name="left" size={16} /></button>
              {i !== 0 && <button type="button" onClick={() => move(i, 0)}>Make cover</button>}
              <button type="button" aria-label="Move right" disabled={i === urls.length - 1} onClick={() => move(i, i + 1)}><Icon name="right" size={16} /></button>
              <button type="button" aria-label="Remove photo" onClick={() => onChange(urls.filter((_, j) => j !== i))}><Icon name="close" size={16} /></button>
            </div>
          </li>
        ))}
        {uploadEnabled && urls.length < MAX_PHOTOS && (
          <li className="photo-add">
            <button type="button" disabled={busy !== null} onClick={() => input.current?.click()}>
              <Icon name="camera" size={24} />
              <span>{busy ?? 'Add photos'}</span>
            </button>
            <input ref={input} type="file" accept="image/jpeg,image/png,image/webp,image/heic" multiple hidden onChange={(e) => upload(e.target.files)} />
          </li>
        )}
      </ul>
      {!uploadEnabled && !allowLinks && <p className="muted small">Photo upload isn’t switched on yet. Send your photos to our team on WhatsApp and we’ll add them.</p>}
      {allowLinks && (
        <div className="row">
          <input type="url" value={link} placeholder="https://… photo link" onChange={(e) => setLink(e.target.value)} />
          <button type="button" className="btn btn-sm btn-outline" onClick={addLink} disabled={!link}>Add link</button>
        </div>
      )}
      {error && <p className="alert alert-error">{error}</p>}
      <p className="muted small">Landscape photos look best. Daylight shots of the lawn, pool and rooms first. Up to {MAX_PHOTOS} photos, {MAX_MB} MB each.</p>
    </div>
  )
}
