import { ArrowUpRight, MapPin } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, photoUrl } from '../lib/api'
import { dateParts, money } from '../lib/format'
import type { EventPhoto, EventSummary } from '../types'
import { EventPosterMotif } from './FestivalArt'
import { StatusPill } from './ui'

function seedFromId(id: string, fallback = 0) {
  if (!id) return fallback
  let sum = fallback
  for (let i = 0; i < id.length; i++) sum += id.charCodeAt(i)
  return sum
}

export function EventCard({ event, organizer = false, index = 0 }: { event: EventSummary, organizer?: boolean, index?: number }) {
  const date = dateParts(event.start)
  const from = event.ticketTypes?.length ? Math.min(...event.ticketTypes.map((t) => t.price)) : undefined
  const motifSeed = seedFromId(event.id, index)
  const themeClass = `poster-theme-${motifSeed % 4}`
  const [coverUrl, setCoverUrl] = useState('')

  useEffect(() => {
    let active = true
    api<EventPhoto[]>(`/events/${event.id}/photos`)
      .then((list) => {
        if (active && list[0]?.photoUrl) setCoverUrl(photoUrl(list[0].photoUrl))
      })
      .catch(() => undefined)
    return () => { active = false }
  }, [event.id])

  return (
    <article className={`event-card ${themeClass}`}>
      <Link className="event-visual" to={organizer ? `/organizer/events/${event.id}` : `/events/${event.id}`}>
        {coverUrl ? (
          <>
            <img className="event-cover-photo" src={coverUrl} alt={event.name} loading="lazy" />
            <div className="poster-fx-overlay" aria-hidden="true" />
          </>
        ) : (
          <EventPosterMotif seed={motifSeed} />
        )}
        <div className="date-stamp">
          <span>{date.month}</span>
          <strong>{date.day}</strong>
        </div>
        {event.status && <StatusPill value={event.status} />}
      </Link>
      <div className="event-card-body">
        <div className="event-meta">
          <span><MapPin size={15} />{event.venue}</span>
          {from !== undefined && <b>From {money(from)}</b>}
        </div>
        <h3><Link to={organizer ? `/organizer/events/${event.id}` : `/events/${event.id}`}>{event.name}</Link></h3>
        <Link className="button primary wide" to={organizer ? `/organizer/events/${event.id}` : `/events/${event.id}`}>
          {organizer ? 'Manage stage' : 'Grab passes'} <ArrowUpRight size={16} />
        </Link>
      </div>
    </article>
  )
}
