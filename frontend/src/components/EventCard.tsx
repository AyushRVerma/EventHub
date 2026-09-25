import { ArrowUpRight, MapPin } from 'lucide-react'
import { Link } from 'react-router-dom'
import { dateParts, money } from '../lib/format'
import type { EventSummary } from '../types'
import { StatusPill } from './ui'

export function EventCard({ event, organizer = false }: { event: EventSummary, organizer?: boolean }) {
  const date = dateParts(event.start)
  const from = event.ticketTypes?.length ? Math.min(...event.ticketTypes.map((t) => t.price)) : undefined
  return <article className="event-card">
    <Link className="event-visual" to={organizer ? `/organizer/events/${event.id}` : `/events/${event.id}`}>
      <div className="visual-pattern"><span>{date.month}</span><strong>{date.day}</strong></div>
      {event.status && <StatusPill value={event.status} />}
    </Link>
    <div className="event-card-body">
      <div className="event-meta"><span><MapPin size={15} />{event.venue}</span>{from !== undefined && <b>From {money(from)}</b>}</div>
      <h3><Link to={organizer ? `/organizer/events/${event.id}` : `/events/${event.id}`}>{event.name}</Link></h3>
      <Link className="text-link" to={organizer ? `/organizer/events/${event.id}` : `/events/${event.id}`}>{organizer ? 'Manage event' : 'View details'} <ArrowUpRight size={16} /></Link>
    </div>
  </article>
}
