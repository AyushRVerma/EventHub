import { CalendarDays, Check, CheckCircle2, ChevronRight, Clock, CreditCard, Flame, ImagePlus, Landmark, MapPin, ShieldCheck, Smartphone, Sparkles, Ticket, Users, Wallet, X } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { useAuth } from '../auth/AuthProvider'
import { EventPosterMotif } from '../components/FestivalArt'
import { ErrorState, Loading, PageHeader } from '../components/ui'
import { api, ApiError, photoUrl } from '../lib/api'
import { dateTime, money } from '../lib/format'
import { waitForCheckoutPass, WaitingRoomCancelledError } from '../lib/waitingRoom'
import type { EventDetails, EventPhoto, WaitingRoomStatus } from '../types'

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
  const [payingDemo, setPayingDemo] = useState(false)
  const [demoOrder, setDemoOrder] = useState<{ ticketId: string, orderId: string, amount: number, currency: string, tierName: string } | null>(null)
  const [payMethod, setPayMethod] = useState<'upi' | 'card' | 'netbanking' | 'wallet'>('upi')
  const [demoStep, setDemoStep] = useState<'method' | 'verify' | 'done'>('method')
  const [demoPaymentId, setDemoPaymentId] = useState('')
  const [demoOtp, setDemoOtp] = useState('123456')
  const [mosaicOffset, setMosaicOffset] = useState(0)
  const [lightboxUrl, setLightboxUrl] = useState('')
  const [waitingStatus, setWaitingStatus] = useState<WaitingRoomStatus | null>(null)
  const [error, setError] = useState('')
  const fileRef = useRef<HTMLInputElement>(null)
  const waitingAbortRef = useRef<AbortController | null>(null)
  const selectedType = useMemo(() => event?.ticketTypes.find((t) => t.id === selected), [event, selected])
  const load = async () => {
    setError('')
    try {
      const [details, gallery] = await Promise.all([api<EventDetails>(`/published-events/${eventId}`), api<EventPhoto[]>(`/events/${eventId}/photos`)])
      setEvent(details); setPhotos(gallery); setSelected(details.ticketTypes[0]?.id || '')
    } catch (e) { setError(e instanceof Error ? e.message : 'Event could not be loaded') }
  }
  useEffect(() => { load() }, [eventId])
  useEffect(() => () => waitingAbortRef.current?.abort(), [])
  const cancelWaitingRoom = () => {
    waitingAbortRef.current?.abort()
    waitingAbortRef.current = null
    setWaitingStatus(null)
    toast.info('Left the waiting room.')
  }
  const buy = async () => {
    if (!auth.authenticated) return auth.login(window.location.href)
    if (!auth.hasRole('ROLE_ATTENDEE')) return toast.error('Only attendee accounts can buy tickets.')
    if (!selectedType) return
    setBusy(true)
    const controller = new AbortController()
    waitingAbortRef.current = controller
    try {
      await waitForCheckoutPass(eventId, {
        signal: controller.signal,
        onStatus: (status) => {
          setWaitingStatus(status.status === 'ADMITTED' ? null : status)
        },
      })
      const order = await api<{ ticketId: string, orderId: string, amount: number, currency: string, keyId: string }>(`/events/${eventId}/ticket-types/${selectedType.id}/tickets`, { method: 'POST', headers: { 'Idempotency-Key': crypto.randomUUID() } })
      if (order.keyId === 'rzp_demo_local') {
        setDemoStep('method')
        setDemoOtp('123456')
        setDemoPaymentId('')
        setDemoOrder({
          ticketId: order.ticketId,
          orderId: order.orderId,
          amount: order.amount,
          currency: order.currency,
          tierName: selectedType.name,
        })
        return
      }
      if (!(await loadRazorpay()) || !window.Razorpay) throw new Error('Payment checkout could not be loaded')
      new window.Razorpay({
        key: order.keyId,
        amount: order.amount,
        currency: order.currency,
        order_id: order.orderId,
        name: 'EventHub',
        description: `${event?.name} · ${selectedType.name}`,
        handler: async (response: { razorpay_order_id?: string; razorpay_payment_id?: string; razorpay_signature?: string }) => {
          try {
            await api('/payments/verify', {
              method: 'POST',
              body: JSON.stringify({
                razorpayOrderId: response.razorpay_order_id || order.orderId,
                razorpayPaymentId: response.razorpay_payment_id,
                razorpaySignature: response.razorpay_signature,
              }),
            })
            toast.success('Payment confirmed! Your digital ticket is ready.')
            navigate(`/tickets/${order.ticketId}`)
          } catch (err) {
            toast.error(err instanceof Error ? err.message : 'Payment could not be verified yet. Check My Tickets in a moment.')
          }
        },
        modal: { ondismiss: () => toast.info('Checkout closed. Your reservation will expire automatically.') },
        theme: { color: '#e9583e' },
      }).open()
    } catch (e) {
      if (e instanceof WaitingRoomCancelledError || (e instanceof Error && e.name === 'AbortError') || controller.signal.aborted) {
        return
      }
      const message = e instanceof Error ? e.message : 'Could not start checkout'
      toast.error(message)
      if (e instanceof ApiError && /sold out|available/i.test(message)) toast('This tier may be full. Join its waitlist below.')
    } finally {
      if (waitingAbortRef.current === controller) {
        waitingAbortRef.current = null
      }
      setWaitingStatus(null)
      setBusy(false)
    }
  }
  const confirmDemoPayment = async () => {
    if (!demoOrder) return
    if (demoOtp.trim().length < 4) {
      toast.error('Please enter the 6-digit test OTP (default: 123456).')
      return
    }
    setPayingDemo(true)
    try {
      const res = await api<{ paymentId: string }>(`/demo-payments/${demoOrder.ticketId}/confirm`, { method: 'POST' })
      setDemoPaymentId(res.paymentId)
      setDemoStep('done')
      toast.success('Razorpay demo payment authorized!')
    } catch (e) {
      toast.error(e instanceof Error ? e.message : 'Demo payment failed')
    } finally {
      setPayingDemo(false)
    }
  }
  const openPaidTicket = () => {
    if (!demoOrder) return
    const id = demoOrder.ticketId
    setDemoOrder(null)
    navigate(`/tickets/${id}`)
  }
  const dismissDemoPayment = () => {
    setDemoOrder(null)
    setDemoStep('method')
    toast.info('Payment cancelled. Your reservation stays pending until expiry.')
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
  const photoAt = (idx: number) => photos.length ? photoUrl(photos[(idx + mosaicOffset) % photos.length].photoUrl) : ''
  const mainPhoto = photoAt(0)
  const leftPhoto = photoAt(1)
  const topRightPhoto = photoAt(2)
  const bottomRightPhoto = photoAt(3)
  const cycleMosaic = () => setMosaicOffset((prev) => prev + 1)

  return <div className="page page-width details-page">
    <PageHeader back="/events" eyebrow="Live Show Pass" title={event.name} />

    {/* 4-PANEL BENTO PHOTO MOSAIC HERO (BOLTT / HUGEL INSPO) */}
    <section className="event-mosaic" aria-label="Event showcase gallery">
      {/* Left Tall Panel */}
      <button type="button" className="mosaic-tile mosaic-left" onClick={() => leftPhoto && setLightboxUrl(leftPhoto)}>
        {leftPhoto ? (
          <>
            <img src={leftPhoto} alt={`${event.name} stage vibe`} className={photos.length === 1 ? 'fx-duotone-left' : ''} />
            <div className="poster-fx-overlay" aria-hidden="true" />
          </>
        ) : (
          <EventPosterMotif seed={eventId.length + 1} />
        )}
        <span className="mosaic-chip"><Flame size={12} /> STAGE ENERGY</span>
      </button>

      {/* Center Wide Feature Panel */}
      <button type="button" className="mosaic-tile mosaic-center" onClick={() => mainPhoto && setLightboxUrl(mainPhoto)}>
        {mainPhoto ? (
          <>
            <img src={mainPhoto} alt={event.name} />
            <div className="mosaic-center-scrim" aria-hidden="true" />
          </>
        ) : (
          <EventPosterMotif seed={eventId.length + event.name.length} />
        )}
        <div className="mosaic-center-overlay">
          <span className="mosaic-presents"><Sparkles size={13} /> EVENTHUB PRESENTS</span>
          <h2>{event.name}</h2>
          <small>{event.venue} · {dateTime(event.start)}</small>
        </div>
      </button>

      {/* Right Stacked Pair */}
      <div className="mosaic-right-stack">
        <button type="button" className="mosaic-tile mosaic-top-right" onClick={() => topRightPhoto && setLightboxUrl(topRightPhoto)}>
          {topRightPhoto ? (
            <>
              <img src={topRightPhoto} alt={`${event.name} highlight`} className={photos.length < 3 ? 'fx-duotone-cyan' : ''} />
              <div className="poster-fx-overlay" aria-hidden="true" />
            </>
          ) : (
            <EventPosterMotif seed={eventId.length + 2} />
          )}
          <span className="mosaic-date-badge">
            <b>{new Date(event.start).getDate().toString().padStart(2, '0')}</b>
            <i>{new Intl.DateTimeFormat('en', { month: 'short' }).format(new Date(event.start)).toUpperCase()}</i>
          </span>
        </button>

        <div className="mosaic-tile mosaic-bottom-right">
          <button type="button" className="mosaic-inner-btn" onClick={() => bottomRightPhoto && setLightboxUrl(bottomRightPhoto)}>
            {bottomRightPhoto ? (
              <>
                <img src={bottomRightPhoto} alt={`${event.name} crowd view`} className={photos.length < 4 ? 'fx-duotone-gold' : ''} />
                <div className="poster-fx-overlay" aria-hidden="true" />
              </>
            ) : (
              <EventPosterMotif seed={eventId.length + 3} />
            )}
            <span className="mosaic-chip yellow">{photos.length > 1 ? `${photos.length} PHOTOS` : 'VIP GALLERY'}</span>
          </button>
          <button
            type="button"
            className="mosaic-next-btn"
            onClick={cycleMosaic}
            title="Cycle showcase photos"
            aria-label="Cycle showcase photos"
          >
            <ChevronRight size={20} />
          </button>
        </div>
      </div>
    </section>

    <div className="detail-layout"><div>
      <section className="about-block">
        <h2>About</h2>
        <p>Catch <b>{event.name}</b> live at <b>{event.venue}</b>. Pick your pass tier below, lock in your seat with instant checkout, and get a scannable digital QR pass right away.</p>
      </section>
      <div className="detail-facts"><div><CalendarDays /><span><small>Date & time</small><b>{dateTime(event.start)}</b></span></div><div><MapPin /><span><small>Venue</small><b>{event.venue}</b></span></div></div>
      <section className="subsection"><h2>Choose your pass</h2><div className="ticket-options">{event.ticketTypes.map((type) => <button key={type.id} className={`ticket-option ${selected === type.id ? 'selected' : ''}`} onClick={() => setSelected(type.id)}><span>{selected === type.id && <Check size={15} />}{type.name}<small>{type.description || 'Admission to the event'}</small></span><strong>{money(type.price)}</strong></button>)}</div></section>
      <section className="subsection"><div className="section-heading compact"><div><h2>Community gallery</h2><p>Moments shared by attendees.</p></div>{auth.authenticated && <><input ref={fileRef} hidden type="file" accept="image/jpeg,image/png,image/webp" onChange={(e) => upload(e.target.files?.[0])} /><button className="button secondary" onClick={() => fileRef.current?.click()}><ImagePlus size={17} /> Add photo</button></>}</div>{photos.length ? <div className="photo-grid">{photos.map((photo) => <figure key={photo.photoId}><img src={photoUrl(photo.photoUrl)} alt={photo.fileName} onClick={() => setLightboxUrl(photoUrl(photo.photoUrl))} /><figcaption>By {photo.uploaderName}</figcaption></figure>)}</div> : <div className="quiet-panel"><ImagePlus /> Be the first to share a photo from this event.</div>}</section>
    </div><aside className="checkout-card"><div className="live-sale-pill"><i /> General Sale is live now</div><h3>{selectedType?.name || 'Select a pass'}</h3><div className="checkout-price">{money(selectedType?.price)}</div><ul><li><Ticket /> One digital ticket</li><li><Users /> Secure attendee checkout</li><li><CalendarDays /> {dateTime(event.start)}</li></ul>{waitingStatus && <div className="waiting-room-box" role="status" aria-live="polite"><div className="waiting-room-head"><Clock size={16} /><strong>Waiting Room Active</strong></div><p>{waitingStatus.message}{waitingStatus.totalWaiting ? ` (${waitingStatus.totalWaiting} in queue)` : ''}</p><button type="button" className="text-button" onClick={cancelWaitingRoom}>Leave queue</button></div>}<button className="button primary wide large" onClick={buy} disabled={!selectedType || busy}>{waitingStatus ? `In queue (#${waitingStatus.position ?? 1})…` : busy ? 'Preparing checkout…' : 'Reserve & pay'}</button><button className="text-button wide" onClick={joinWaitlist} disabled={busy}>Join waitlist instead</button><small>Payments are securely processed by Razorpay.</small></aside></div>
    {lightboxUrl && (
      <div className="demo-pay-backdrop" onClick={() => setLightboxUrl('')} role="dialog" aria-modal="true" aria-label="Full photo preview">
        <div className="lightbox-card" onClick={(e) => e.stopPropagation()}>
          <button type="button" className="demo-pay-close lightbox-close" onClick={() => setLightboxUrl('')} aria-label="Close photo"><X size={18} /></button>
          <img src={lightboxUrl} alt={event.name} />
        </div>
      </div>
    )}
    {demoOrder && (
      <div className="demo-pay-backdrop" role="dialog" aria-modal="true" aria-labelledby="demo-pay-title">
        <div className="demo-pay-modal">
          <div className="demo-pay-header">
            <div>
              <span className="demo-pay-badge">RAZORPAY DEMO CHECKOUT</span>
              <h3 id="demo-pay-title">{event.name}</h3>
              <small>{demoOrder.tierName} · Order {demoOrder.orderId}</small>
            </div>
            <button className="demo-pay-close" onClick={dismissDemoPayment} aria-label="Close checkout" disabled={payingDemo}><X size={18} /></button>
          </div>
          <div className="demo-pay-amount">
            <span>Payable Total</span>
            <strong>{money(demoOrder.amount / 100)}</strong>
          </div>
          {demoStep === 'method' && (
            <>
              <div className="demo-pay-methods">
                <p>1. Choose payment method</p>
                <div className="demo-method-grid">
                  <button type="button" className={payMethod === 'upi' ? 'active' : ''} onClick={() => setPayMethod('upi')}>
                    <Smartphone size={18} />
                    <span><b>UPI / QR</b><small>attendee@okaxis</small></span>
                  </button>
                  <button type="button" className={payMethod === 'card' ? 'active' : ''} onClick={() => setPayMethod('card')}>
                    <CreditCard size={18} />
                    <span><b>Test Card</b><small>•••• 1111 (Visa)</small></span>
                  </button>
                  <button type="button" className={payMethod === 'netbanking' ? 'active' : ''} onClick={() => setPayMethod('netbanking')}>
                    <Landmark size={18} />
                    <span><b>Netbanking</b><small>HDFC · ICICI · SBI</small></span>
                  </button>
                  <button type="button" className={payMethod === 'wallet' ? 'active' : ''} onClick={() => setPayMethod('wallet')}>
                    <Wallet size={18} />
                    <span><b>Wallet</b><small>Amazon Pay · Paytm</small></span>
                  </button>
                </div>
                <div className="demo-method-detail">
                  {payMethod === 'upi' && <small>UPI ID: <b>attendee@okaxis</b> (Demo instant request)</small>}
                  {payMethod === 'card' && <small>Visa Demo Card: <b>4111 •••• •••• 1111</b> · Exp <b>12/29</b></small>}
                  {payMethod === 'netbanking' && <small>Selected Bank: <b>HDFC Bank Demo Portal</b></small>}
                  {payMethod === 'wallet' && <small>Selected Wallet: <b>Paytm Test Wallet</b></small>}
                </div>
              </div>
              <div className="demo-pay-actions">
                <button className="button primary large wide" onClick={() => setDemoStep('verify')}>
                  Continue to Pay {money(demoOrder.amount / 100)}
                </button>
                <button className="button secondary wide" onClick={dismissDemoPayment}>
                  Cancel Payment
                </button>
              </div>
            </>
          )}
          {demoStep === 'verify' && (
            <>
              <div className="demo-pay-methods">
                <p>2. Razorpay Bank / UPI Verification</p>
                <div className="demo-verify-box">
                  <small>Paying via <b>{payMethod.toUpperCase()}</b> · Order <code>{demoOrder.orderId}</code></small>
                  <label>
                    Enter Test OTP / Approval Code
                    <input value={demoOtp} onChange={(e) => setDemoOtp(e.target.value)} maxLength={6} placeholder="123456" />
                  </label>
                </div>
              </div>
              <div className="demo-pay-actions">
                <button className="button primary large wide" onClick={confirmDemoPayment} disabled={payingDemo}>
                  {payingDemo ? 'Authorizing with Razorpay…' : `Authorize & Pay ${money(demoOrder.amount / 100)}`}
                </button>
                <button className="button secondary wide" onClick={() => setDemoStep('method')} disabled={payingDemo}>
                  Back to Payment Options
                </button>
              </div>
            </>
          )}
          {demoStep === 'done' && (
            <>
              <div className="demo-pay-success">
                <CheckCircle2 size={46} />
                <h4>Razorpay Payment Confirmed</h4>
                <p>Your payment of <b>{money(demoOrder.amount / 100)}</b> is captured and your digital QR ticket is generated.</p>
                <div className="demo-receipt-ids">
                  <span>Payment ID: <code>{demoPaymentId}</code></span>
                  <span>Order ID: <code>{demoOrder.orderId}</code></span>
                </div>
              </div>
              <div className="demo-pay-actions">
                <button className="button primary large wide" onClick={openPaidTicket}>
                  View Ticket &amp; QR Code →
                </button>
              </div>
            </>
          )}
          <div className="demo-pay-foot"><ShieldCheck size={14} /> Simulated Razorpay test checkout · No real money charged</div>
        </div>
      </div>
    )}
  </div>
}
