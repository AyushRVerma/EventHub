import { ArrowRight, CalendarDays, CheckCircle2, IndianRupee, Plus, Ticket, Users } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { EventCard } from '../components/EventCard'
import { Empty, ErrorState, Loading, PageHeader } from '../components/ui'
import { api } from '../lib/api'
import { money } from '../lib/format'
import type { Analytics, EventSummary, Page } from '../types'

export function OrganizerDashboard() {
  const [analytics, setAnalytics] = useState<Analytics>()
  const [events, setEvents] = useState<Page<EventSummary>>()
  const [error, setError] = useState('')
  const load = useCallback(async () => { try { const [a, e] = await Promise.all([api<Analytics>('/organizer/analytics'), api<Page<EventSummary>>('/events?size=6&sort=start,desc')]); setAnalytics(a); setEvents(e) } catch (err) { setError(err instanceof Error ? err.message : 'Dashboard could not be loaded') } }, [])
  useEffect(() => { load() }, [load])
  if (error) return <div className="page page-width"><ErrorState message={error} retry={load} /></div>
  if (!analytics || !events) return <Loading label="Preparing your dashboard" />
  const metrics = [{ label: 'Total revenue', value: money(analytics.totalRevenueINR), icon: IndianRupee }, { label: 'Tickets sold', value: analytics.totalTicketsSold, icon: Ticket }, { label: 'Published events', value: analytics.publishedEvents, icon: CalendarDays }, { label: 'Guests checked in', value: analytics.totalTicketsValidated, icon: CheckCircle2 }, { label: 'On waitlists', value: analytics.totalWaitlistCount, icon: Users }]
  return <div className="page page-width"><PageHeader eyebrow="Organizer studio" title="Your events, at a glance" text={`${analytics.totalEvents} event${analytics.totalEvents === 1 ? '' : 's'} across draft, live, and completed.`} action={<Link className="button primary" to="/organizer/events/new"><Plus size={17} /> Create event</Link>} /><div className="metric-grid">{metrics.map(({ label, value, icon: Icon }) => <div className="metric" key={label}><Icon /><span>{label}</span><strong>{value}</strong></div>)}</div><div className="section-heading compact"><div><span className="eyebrow">Your catalogue</span><h2>Recent events</h2></div><Link className="text-link" to="/validate">Open ticket validator <ArrowRight size={16} /></Link></div>{events.content.length ? <div className="event-grid">{events.content.map((event) => <EventCard organizer event={event} key={event.id} />)}</div> : <Empty title="Create your first event" text="Add details, ticket tiers, and publish whenever you're ready." action={<Link className="button primary" to="/organizer/events/new">Create event</Link>} />}</div>
}
