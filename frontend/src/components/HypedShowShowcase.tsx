import { ArrowRight, CalendarDays, Flame, MapPin, Pause, Play, RotateCcw, Sparkles, Ticket, Zap } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, photoUrl } from '../lib/api'
import { dateTime, money } from '../lib/format'
import { soundVibes, VIBE_PRESETS } from '../lib/soundVibes'
import type { EventPhoto, EventSummary } from '../types'
import { EventPosterMotif } from './FestivalArt'

interface HypedItem {
  event: EventSummary
  photoUrl: string
  punchWord: string
}

const PRIORITY_ARTISTS = ['Arijit', 'Honey Singh', 'Diljit', 'Rahman', 'Karan Aujla', 'Badshah', 'AP Dhillon', 'Atif']
const PUNCH_WORDS = ['SOUL DROP', 'BASS OVERDRIVE', 'ARENA TAKEOVER', 'LIVE ANTHEM', 'CROWD ERUPTION', 'FESTIVAL CLIMAX']
const EQ_HEIGHTS = [38, 72, 95, 56, 84, 42, 98, 66, 90, 48, 86, 62, 94, 52, 78, 44, 92, 68, 82, 46]

function pickHyped(events: EventSummary[]): EventSummary[] {
  const sorted = [...events].sort((a, b) => {
    const ai = PRIORITY_ARTISTS.findIndex((k) => a.name.toLowerCase().includes(k.toLowerCase()))
    const bi = PRIORITY_ARTISTS.findIndex((k) => b.name.toLowerCase().includes(k.toLowerCase()))
    const ra = ai === -1 ? 99 : ai
    const rb = bi === -1 ? 99 : bi
    return ra - rb
  })
  return sorted.slice(0, 6)
}

export function HypedShowShowcase({ events, onReplayIntro }: { events: EventSummary[], onReplayIntro?: () => void }) {
  const topEvents = useMemo(() => pickHyped(events), [events])
  const [items, setItems] = useState<HypedItem[]>([])
  const [activeIdx, setActiveIdx] = useState(0)
  const [playing, setPlaying] = useState(true)
  const [hovered, setHovered] = useState(false)
  const [reelTick, setReelTick] = useState(0)
  const [introBurst, setIntroBurst] = useState(true)

  useEffect(() => {
    if (!topEvents.length) return
    let mounted = true
    Promise.all(
      topEvents.map(async (event, idx) => {
        const photos = await api<EventPhoto[]>(`/events/${event.id}/photos`).catch(() => [] as EventPhoto[])
        return {
          event,
          photoUrl: photos[0]?.photoUrl ? photoUrl(photos[0].photoUrl) : '',
          punchWord: PUNCH_WORDS[idx % PUNCH_WORDS.length],
        }
      })
    ).then((resolved) => {
      if (mounted) {
        setItems(resolved)
        setActiveIdx(0)
        setIntroBurst(true)
      }
    })
    return () => { mounted = false }
  }, [topEvents])

  // Opening intro veil reveal automatically clears after entrance sweep
  useEffect(() => {
    if (!introBurst) return
    const t = window.setTimeout(() => setIntroBurst(false), 1500)
    return () => window.clearTimeout(t)
  }, [introBurst])

  // High-energy auto-cut promo reel loop
  useEffect(() => {
    if (!playing || hovered || items.length <= 1) return
    const timer = window.setInterval(() => {
      setActiveIdx((prev) => (prev + 1) % items.length)
      setReelTick((t) => t + 1)
    }, 7000)
    return () => window.clearInterval(timer)
  }, [playing, hovered, items.length])

  const selectSlide = (idx: number) => {
    setActiveIdx(idx)
    setReelTick((t) => t + 1)
    const preset = VIBE_PRESETS[idx % VIBE_PRESETS.length]
    if (soundVibes.getState().playing) {
      soundVibes.setVibe(preset.id, true)
    } else {
      soundVibes.playTransitionChime(preset.id)
    }
  }

  const replayIntro = () => {
    setActiveIdx(0)
    setReelTick((t) => t + 1)
    setIntroBurst(true)
    setPlaying(true)
    onReplayIntro?.()
  }

  if (!items.length) return null
  const active = items[activeIdx] || items[0]
  const minPrice = active.event.ticketTypes?.length
    ? Math.min(...active.event.ticketTypes.map((t) => t.price))
    : undefined

  return (
    <section
      className={`hyped-showcase ${introBurst ? 'intro-active' : ''}`}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      aria-label="Most Hyped Shows Promo Reel"
    >
      {/* Opening Reveal Curtains / Blade Sweep on Frontpage Load */}
      {introBurst && (
        <div className="reel-intro-veil" aria-hidden="true">
          <span>EVENTHUB 2027 · DROP LOADING</span>
        </div>
      )}

      {/* Animated Concert Lasers & Halftone Glow */}
      <div className="hyped-bg-glow" aria-hidden="true" />
      <div className="stage-laser laser-left" aria-hidden="true" />
      <div className="stage-laser laser-right" aria-hidden="true" />

      <div className="hyped-topbar">
        <div className="hyped-top-left">
          <span className="eyebrow sticker-badge"><Flame size={14} /> Featured Promo Reel</span>
          <span className="rec-pill"><i /> {playing && !hovered ? 'Auto-Cut Live' : 'Paused'}</span>
        </div>
        <div className="hyped-top-controls">
          <button type="button" className="reel-ctrl-btn" onClick={() => setPlaying((p) => !p)}>
            {playing ? <><Pause size={13} /> Pause Reel</> : <><Play size={13} /> Play Reel</>}
          </button>
          <button type="button" className="reel-ctrl-btn" onClick={replayIntro}>
            <RotateCcw size={13} /> Replay Reveal
          </button>
          <span className="hyped-counter">0{activeIdx + 1} / 0{items.length}</span>
        </div>
      </div>

      <div className="hyped-arena">
        {/* LEFT VERTICAL SLANTED ARTIST PICKER RAIL */}
        <div className="hyped-rail" role="tablist" aria-label="Choose featured show">
          {items.map((item, idx) => (
            <button
              key={item.event.id}
              type="button"
              role="tab"
              aria-selected={idx === activeIdx}
              className={`rail-slot ${idx === activeIdx ? 'active' : ''}`}
              onClick={() => selectSlide(idx)}
            >
              {item.photoUrl ? (
                <img src={item.photoUrl} alt={item.event.name} />
              ) : (
                <EventPosterMotif seed={idx} />
              )}
              <span className="rail-tag">#{idx + 1}</span>
            </button>
          ))}
        </div>

        {/* CENTER VIDEO-STYLE HYPE CUT SPOTLIGHT */}
        <div className="hyped-spotlight" key={`${active.event.id}-${reelTick}`}>
          <div className="spotlight-poster-wrap video-edit-frame">
            {active.photoUrl ? (
              <>
                <img className="spotlight-poster reel-motion" src={active.photoUrl} alt={active.event.name} />
                {/* RGB Chromatic Flash Ghost Layers for Hype Video Cut */}
                <img className="rgb-echo echo-pink" src={active.photoUrl} alt="" aria-hidden="true" />
                <img className="rgb-echo echo-cyan" src={active.photoUrl} alt="" aria-hidden="true" />
              </>
            ) : (
              <EventPosterMotif seed={activeIdx} />
            )}

            {/* Sweeping Lens Flare & Flash Cut White Frame */}
            <div className="reel-flash-cut" aria-hidden="true" />
            <div className="reel-flare-sweep" aria-hidden="true" />
            <div className="reel-viewfinder" aria-hidden="true">
              <span className="vf-tl" />
              <span className="vf-tr" />
              <span className="vf-bl" />
              <span className="vf-br" />
            </div>

            <span className="spotlight-live-chip"><Zap size={13} /> Top Pick</span>
            <span className="kinetic-punch-tag">{active.punchWord}</span>

            {/* Live Jumping Audio Spectrum Visualizer */}
            <div className="audio-eq" aria-hidden="true">
              {EQ_HEIGHTS.map((h, i) => (
                <i
                  key={i}
                  style={{
                    height: `${h}%`,
                    animationDelay: `${i * 0.06}s`,
                  }}
                />
              ))}
            </div>

            {/* Cut Progress Bar */}
            {playing && !hovered && items.length > 1 && (
              <div className="reel-progress" key={`bar-${reelTick}`} aria-hidden="true" />
            )}
          </div>

          <div className="spotlight-caption kinetic-caption">
            <h2>{active.event.name}</h2>
            <p><MapPin size={15} /> {active.event.venue} · {dateTime(active.event.start)}</p>
          </div>
        </div>

        {/* CLEAN SHOW DETAILS & PASS CARD */}
        <aside className="hyped-hud simple-info" key={`hud-${active.event.id}-${reelTick}`}>
          <div className="info-card-top">
            <span className="info-label">FEATURED SHOW</span>
            {minPrice !== undefined && (
              <div className="info-price-row">
                <small>Passes from</small>
                <strong>{money(minPrice)}</strong>
              </div>
            )}
          </div>

          <div className="info-meta-list">
            <div>
              <CalendarDays size={16} />
              <span>{dateTime(active.event.start)}</span>
            </div>
            <div>
              <MapPin size={16} />
              <span>{active.event.venue}</span>
            </div>
          </div>

          {active.event.ticketTypes && active.event.ticketTypes.length > 0 && (
            <div className="info-tiers">
              {active.event.ticketTypes.slice(0, 2).map((tier) => (
                <div className="info-tier-row" key={tier.id}>
                  <span><Ticket size={14} /> {tier.name}</span>
                  <b>{money(tier.price)}</b>
                </div>
              ))}
            </div>
          )}

          <div className="hud-actions">
            <Link className="button primary large wide" to={`/events/${active.event.id}`}>
              Book Tickets <ArrowRight size={18} />
            </Link>
            <Link className="button ghost wide" to="/events">
              Browse Full Lineup
            </Link>
          </div>
        </aside>
      </div>
    </section>
  )
}

/**
 * Orbital Semicircle Showcase inspired by Image 1 ("Gather here").
 */
export function OrbitalArchShowcase({ events }: { events: EventSummary[] }) {
  const [cards, setCards] = useState<{ event: EventSummary, photoUrl: string }[]>([])

  useEffect(() => {
    const sample = events.slice(0, 9)
    if (!sample.length) return
    let mounted = true
    Promise.all(
      sample.map(async (event) => {
        const photos = await api<EventPhoto[]>(`/events/${event.id}/photos`).catch(() => [] as EventPhoto[])
        return { event, photoUrl: photos[0]?.photoUrl ? photoUrl(photos[0].photoUrl) : '' }
      })
    ).then((res) => { if (mounted) setCards(res) })
    return () => { mounted = false }
  }, [events])

  if (cards.length < 5) return null

  return (
    <section className="arch-showcase" aria-label="Featured Festival Universe">
      <div className="arch-stage">
        <div className="arch-ring">
          {cards.slice(0, 7).map((item, idx) => (
            <Link
              key={item.event.id}
              to={`/events/${item.event.id}`}
              className={`arch-card arch-pos-${idx}`}
              title={item.event.name}
            >
              {item.photoUrl ? (
                <img src={item.photoUrl} alt={item.event.name} loading="lazy" />
              ) : (
                <EventPosterMotif seed={idx} />
              )}
              <span>{item.event.name.split(':')[0]}</span>
            </Link>
          ))}
        </div>

        <div className="arch-center-copy">
          <span className="eyebrow sticker-badge yellow"><Sparkles size={13} /> Live Shows Ready</span>
          <h2>GATHER YOUR<br />CROWD HERE</h2>
          <p>Tap any floating concert card around the arch or jump straight into the full lineup.</p>
          <Link className="button primary large" to="/events">
            Explore All Shows <ArrowRight size={18} />
          </Link>
        </div>
      </div>
    </section>
  )
}
