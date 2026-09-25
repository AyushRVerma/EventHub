import { CalendarDays, Check, ImagePlus, MapPin, Ticket, Users } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { useAuth } from '../auth/AuthProvider'
import { ErrorState, Loading, PageHeader } from '../components/ui'
import { api, ApiError, photoUrl } from '../lib/api'
import { dateTime, money } from '../lib/format'
import type { EventDetails, EventPhoto } from '../types'

declare global { interface Window { Razorpay?: new (options: Record<string, unknown>) => { open: () => void } } }

const loadRazorpay = () => new Promise<boolean>((resolve) => {
  if (window.Razorpay) return resolve(true)
  const script = document.createElement('script'); script.src = 'https://checkout.razorpay.com/v1/checkout.js'; script.onload = () => resolve(true); script.onerror = () => resolve(false); document.body.appendChild(script)
})

export function EventDetailsPage() {
  const { eventId = '' } = useParams()
  const auth = useAuth()
  const navigate = useNavigate()
  const [event, setEvent] = useState<EventDetails>()
  const [photos, setPhotos] = useState<EventPhoto[]>([])
  const [selected, setSelected] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const fileRef = useRef<HTMLInputElement>(null)
  const selectedType = useMemo(() => event?.ticketTypes.find((t) => t.id === selected), [event, selected])
  const load = async () => {
    setError('')
    try {
      const [details, gallery] = await Promise.all([api<EventDetails>(`/published-events/${eventId}`), api<EventPhoto[]>(`/events/${eventId}/photos`)])
      setEvent(details); setPhotos(gallery); setSelected(details.ticketTypes[0]?.id || '')
    } catch (e) { setError(e instanceof Error ? e.message : 'Event could not be loaded') }
  }
  useEffect(() => { load() }, [eventId])
  const buy = async () => {
    if (!auth.authenticated) return auth.login(window.location.href)
    if (!auth.hasRole('ROLE_ATTENDEE')) return toast.error('Only attendee accounts can buy tickets.')
    if (!selectedType) return
    setBusy(true)
    try {
      const order = await api<{ ticketId: string, orderId: string, amount: number, currency: string, keyId: string }>(`/events/${eventId}/ticket-types/${selectedType.id}/tickets`, { method: 'POST', headers: { 'Idempotency-Key': crypto.randomUUID() } })
      if (!(await loadRazorpay()) || !window.Razorpay) throw new Error('Payment checkout could not be loaded')
      new window.Razorpay({ key: order.keyId, amount: order.amount, currency: order.currency, order_id: order.orderId, name: 'EventHub', description: `${event?.name} · ${selectedType.name}`, handler: () => { toast.success('Payment received. Your ticket will appear after confirmation.'); navigate(`/tickets/${order.ticketId}`) }, modal: { ondismiss: () => toast.info('Checkout closed. Your reservation will expire automatically.') }, theme: { color: '#e9583e' } }).open()
    } catch (e) {
      const message = e instanceof Error ? e.message : 'Could not start checkout'
      toast.error(message)
      if (e instanceof ApiError && /sold out|available/i.test(message)) toast('This tier may be full. Join its waitlist below.')
    } finally { setBusy(false) }
  }
  const joinWaitlist = async () => {
    if (!auth.authenticated) return auth.login(window.location.href)
    if (!selectedType) return
    try { const result = await api<{ positionInQueue: number }>(`/ticket-types/${selectedType.id}/waitlist`, { method: 'POST' }); toast.success(`You're on the waitlist at position ${result.positionInQueue}.`) }
    catch (e) { toast.error(e instanceof Error ? e.message : 'Could not join waitlist') }
  }
  const upload = async (file?: File) => {
    if (!file) return
    if (!auth.authenticated) return auth.login(window.location.href)
    const form = new FormData(); form.append('file', file)
    try { await api(`/events/${eventId}/photos`, { method: 'POST', body: form }); toast.success('Photo added to the event gallery.'); await load() }
    catch (e) { toast.error(e instanceof Error ? e.message : 'Upload failed') }
  }
  if (error) return <div className="page page-width"><ErrorState message={error} retry={load} /></div>
  if (!event) return <Loading label="Opening event" />
  return <div className="page page-width details-page">
    <PageHeader back="/events" eyebrow="Event details" title={event.name} />
    <div className="detail-layout"><div>
      <div className="event-banner"><span>EVENTHUB</span><strong>{new Date(event.start).getDate().toString().padStart(2, '0')}</strong><i>{new Intl.DateTimeFormat('en', { month: 'long' }).format(new Date(event.start))}</i></div>
      <div className="detail-facts"><div><CalendarDays /><span><small>Date & time</small><b>{dateTime(event.start)}</b></span></div><div><MapPin /><span><small>Venue</small><b>{event.venue}</b></span></div></div>
      <section className="subsection"><h2>Choose your pass</h2><div className="ticket-options">{event.ticketTypes.map((type) => <button key={type.id} className={`ticket-option ${selected === type.id ? 'selected' : ''}`} onClick={() => setSelected(type.id)}><span>{selected === type.id && <Check size={15} />}{type.name}<small>{type.description || 'Admission to the event'}</small></span><strong>{money(type.price)}</strong></button>)}</div></section>
      <section className="subsection"><div className="section-heading compact"><div><h2>Community gallery</h2><p>Moments shared by attendees.</p></div>{auth.authenticated && <><input ref={fileRef} hidden type="file" accept="image/jpeg,image/png,image/webp" onChange={(e) => upload(e.target.files?.[0])} /><button className="button secondary" onClick={() => fileRef.current?.click()}><ImagePlus size={17} /> Add photo</button></>}</div>{photos.length ? <div className="photo-grid">{photos.map((photo) => <figure key={photo.photoId}><img src={photoUrl(photo.photoUrl)} alt={photo.fileName} /><figcaption>By {photo.uploaderName}</figcaption></figure>)}</div> : <div className="quiet-panel"><ImagePlus /> Be the first to share a photo from this event.</div>}</section>
    </div><aside className="checkout-card"><span className="eyebrow">Your selection</span><h3>{selectedType?.name || 'Select a pass'}</h3><div className="checkout-price">{money(selectedType?.price)}</div><ul><li><Ticket /> One digital ticket</li><li><Users /> Secure attendee checkout</li><li><CalendarDays /> {dateTime(event.start)}</li></ul><button className="button primary wide large" onClick={buy} disabled={!selectedType || busy}>{busy ? 'Preparing checkout…' : 'Reserve & pay'}</button><button className="text-button wide" onClick={joinWaitlist}>Join waitlist instead</button><small>Payments are securely processed by Razorpay.</small></aside></div>
  </div>
}
