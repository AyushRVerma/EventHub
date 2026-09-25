import { CalendarDays, MapPin, Ticket } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Empty, ErrorState, Loading, PageHeader, StatusPill } from '../components/ui'
import { api } from '../lib/api'
import { money } from '../lib/format'
import type { Page, TicketSummary } from '../types'

export function TicketsPage() {
  const [page, setPage] = useState<Page<TicketSummary>>()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const load = useCallback(async (number = 0) => { setLoading(true); try { setPage(await api<Page<TicketSummary>>(`/tickets?size=12&page=${number}`)); setError('') } catch (e) { setError(e instanceof Error ? e.message : 'Tickets could not be loaded') } finally { setLoading(false) } }, [])
  useEffect(() => { load() }, [load])
  return <div className="page page-width"><PageHeader eyebrow="Your passes" title="My tickets" text="Everything you need at the door, all in one place." />{loading ? <Loading /> : error ? <ErrorState message={error} retry={() => load()} /> : !page?.content.length ? <Empty title="No tickets yet" text="When you reserve an event, your ticket will appear here." action={<Link className="button primary" to="/events">Explore events</Link>} /> : <><div className="ticket-list">{page.content.map((ticket) => <Link className="ticket-row" to={`/tickets/${ticket.id}`} key={ticket.id}><div className="ticket-icon"><Ticket /></div><div><StatusPill value={ticket.status} /><h3>{ticket.ticketType.name}</h3><p><CalendarDays size={15} /> Digital event pass <span>·</span> <MapPin size={15} /> Open for details</p></div><strong>{money(ticket.ticketType.price)}</strong><span className="row-arrow">→</span></Link>)}</div><div className="pagination"><button className="button secondary" disabled={page.first} onClick={() => load(page.number - 1)}>Previous</button><span>Page {page.number + 1} of {page.totalPages}</span><button className="button secondary" disabled={page.last} onClick={() => load(page.number + 1)}>Next</button></div></>}</div>
}
