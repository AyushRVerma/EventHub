import { Search } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { EventCard } from '../components/EventCard'
import { Empty, ErrorState, Loading, PageHeader } from '../components/ui'
import { api } from '../lib/api'
import type { EventSummary, Page } from '../types'

export function EventsPage() {
  const [page, setPage] = useState<Page<EventSummary>>()
  const [query, setQuery] = useState('')
  const [submitted, setSubmitted] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const load = useCallback(async (number = 0) => {
    setLoading(true); setError('')
    try { setPage(await api<Page<EventSummary>>(`/published-events?size=9&page=${number}&sort=start,asc${submitted ? `&q=${encodeURIComponent(submitted)}` : ''}`)) }
    catch (e) { setError(e instanceof Error ? e.message : 'Could not load events') }
    finally { setLoading(false) }
  }, [submitted])
  useEffect(() => { load() }, [load])
  return <div className="page page-width">
    <PageHeader eyebrow="Discover" title="Find something unforgettable" text="Browse experiences happening around you." />
    <form className="search-bar" onSubmit={(e) => { e.preventDefault(); setSubmitted(query.trim()) }}><Search /><input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search by event name or venue" aria-label="Search events" /><button className="button primary">Search</button></form>
    {loading ? <Loading label="Finding events" /> : error ? <ErrorState message={error} retry={() => load()} /> : !page?.content.length ? <Empty title="No events found" text="Try a broader search or come back for newly published events." /> : <><div className="results-row"><span>{page.totalElements} event{page.totalElements === 1 ? '' : 's'}</span>{submitted && <button className="text-button" onClick={() => { setQuery(''); setSubmitted('') }}>Clear search</button>}</div><div className="event-grid">{page.content.map((event) => <EventCard key={event.id} event={event} />)}</div><div className="pagination"><button className="button secondary" disabled={page.first} onClick={() => load(page.number - 1)}>Previous</button><span>Page {page.number + 1} of {page.totalPages}</span><button className="button secondary" disabled={page.last} onClick={() => load(page.number + 1)}>Next</button></div></>}
  </div>
}
