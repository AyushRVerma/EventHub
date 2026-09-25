import { ArrowRight, CalendarCheck2, ShieldCheck, Sparkles, TicketCheck } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { EventSummary, Page } from '../types'
import { EventCard } from '../components/EventCard'

export function HomePage() {
  const [events, setEvents] = useState<EventSummary[]>([])
  useEffect(() => { api<Page<EventSummary>>('/published-events?size=3&sort=start,asc').then((p) => setEvents(p.content)).catch(() => undefined) }, [])
  return <>
    <section className="hero">
      <div className="hero-copy"><span className="eyebrow"><Sparkles size={14} /> Curated moments, made simple</span><h1>Find your next<br /><em>great story.</em></h1><p>From intimate workshops to sold-out stages, discover events worth leaving the house for.</p><div className="hero-actions"><Link className="button primary large" to="/events">Explore events <ArrowRight size={18} /></Link><Link className="button secondary large" to="/register">Host an event</Link></div></div>
      <div className="hero-art" aria-hidden="true"><div className="poster poster-back"><span>LIVE</span><strong>21</strong><small>SEPTEMBER</small></div><div className="poster poster-front"><span>EVENTHUB PRESENTS</span><strong>MAKE<br />MEMORIES</strong><i>YOUR CITY · THIS WEEK</i></div><div className="ticket-stub"><TicketCheck /><b>YOU'RE IN</b><small>ADMIT ONE</small></div></div>
    </section>
    <section className="trust-strip"><span><CalendarCheck2 /> Thoughtfully selected</span><span><ShieldCheck /> Secure checkout</span><span><TicketCheck /> Tickets in one place</span></section>
    <section className="section page-width"><div className="section-heading"><div><span className="eyebrow">Coming up</span><h2>Plans worth making</h2></div><Link className="text-link" to="/events">See all events <ArrowRight size={16} /></Link></div>{events.length > 0 ? <div className="event-grid">{events.map((event) => <EventCard key={event.id} event={event} />)}</div> : <div className="quiet-panel">Fresh events are being prepared. Check back soon.</div>}</section>
    <section className="organizer-cta"><div><span className="eyebrow">For organizers</span><h2>Your idea deserves<br />a full house.</h2></div><div><p>Publish events, manage ticket tiers, see sales at a glance, and welcome guests with fast QR validation.</p><Link className="button ink large" to="/register">Start hosting <ArrowRight size={18} /></Link></div></section>
  </>
}
