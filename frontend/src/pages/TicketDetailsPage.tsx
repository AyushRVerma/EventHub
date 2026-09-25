import { CalendarDays, Download, MapPin, RotateCcw, ShieldCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { ErrorState, Loading, PageHeader, StatusPill } from '../components/ui'
import { api, apiBlob } from '../lib/api'
import { dateTime, money } from '../lib/format'
import type { TicketDetails } from '../types'

export function TicketDetailsPage() {
  const { ticketId = '' } = useParams()
  const [ticket, setTicket] = useState<TicketDetails>()
  const [qr, setQr] = useState('')
  const [error, setError] = useState('')
  const load = async () => {
    try {
      const details = await api<TicketDetails>(`/tickets/${ticketId}`); setTicket(details)
      if (details.status === 'PURCHASED') { const blob = await apiBlob(`/tickets/${ticketId}/qr-codes`); setQr(URL.createObjectURL(blob)) }
    } catch (e) { setError(e instanceof Error ? e.message : 'Ticket could not be loaded') }
  }
  useEffect(() => { load(); return () => { if (qr) URL.revokeObjectURL(qr) } }, [ticketId])
  const cancel = async () => { if (!confirm('Cancel this ticket? Paid tickets may enter refund processing.')) return; try { const result = await api<{ message: string }>(`/tickets/${ticketId}/cancel`, { method: 'POST' }); toast.success(result.message); await load() } catch (e) { toast.error(e instanceof Error ? e.message : 'Cancellation failed') } }
  if (error) return <div className="page page-width"><ErrorState message={error} retry={load} /></div>
  if (!ticket) return <Loading label="Opening your ticket" />
  return <div className="page page-width"><PageHeader back="/tickets" eyebrow="Digital ticket" title={ticket.eventName} action={<StatusPill value={ticket.status} />} /><div className="pass-layout"><div className="digital-pass"><div className="pass-top"><span>EVENTHUB PASS</span><strong>{ticket.eventName}</strong><small>{ticket.description || 'General admission'}</small></div><div className="pass-body"><div className="qr-box">{qr ? <img src={qr} alt="Ticket QR code" /> : <ShieldCheck />}</div><p>{qr ? 'Present this QR code at entry' : 'Your QR code becomes available when payment is confirmed.'}</p><code>{ticket.id}</code></div><div className="pass-cut" /></div><aside className="ticket-info"><h2>Ticket details</h2><div><CalendarDays /><span><small>Date & time</small><b>{dateTime(ticket.eventStart)}</b></span></div><div><MapPin /><span><small>Venue</small><b>{ticket.eventVenue}</b></span></div><div><ShieldCheck /><span><small>Price</small><b>{money(ticket.price)}</b></span></div>{qr && <a className="button primary wide" href={qr} download={`eventhub-${ticket.id}.png`}><Download size={17} /> Download QR</a>}{['PURCHASED', 'PENDING_PAYMENT'].includes(ticket.status) && <button className="button danger wide" onClick={cancel}><RotateCcw size={17} /> Cancel ticket</button>}</aside></div></div>
}
