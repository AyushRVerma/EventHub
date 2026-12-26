import { ArrowRight, Flame, Headphones, Music2, Sparkles, TicketCheck, Zap } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { EventCard } from '../components/EventCard'
import { CharacterPortrait, HeroFestivalStage, JazzKeysCharacter } from '../components/FestivalArt'
import { HypedShowShowcase, OrbitalArchShowcase } from '../components/HypedShowShowcase'
import { SpiderVerseIntro } from '../components/SpiderVerseIntro'
import { api, photoUrl } from '../lib/api'
import { soundVibes } from '../lib/soundVibes'
import type { EventPhoto, EventSummary, Page } from '../types'

const marqueeItems = [
  'LIVE CONCERTS',
  'INSTANT QR PASSES',
  'FESTIVAL DROPS',
  'ZERO FOMO',
  'COMEDY NIGHTS',
  'TECH SUMMITS',
  'FRONT-ROW VIBES',
]

export function HomePage() {
  const [allEvents, setAllEvents] = useState<EventSummary[]>([])
  const [showIntro, setShowIntro] = useState(true)
  const [introRunKey, setIntroRunKey] = useState(0)
  const [topPosterUrl, setTopPosterUrl] = useState('')
  const [topShowTitle, setTopShowTitle] = useState('ARIJIT SINGH LIVE!')

  useEffect(() => {
    api<Page<EventSummary>>('/published-events?size=30&sort=start,asc')
      .then((p) => {
        setAllEvents(p.content)
        const arijit = p.content.find((e) => e.name.toLowerCase().includes('arijit')) || p.content[0]
        if (arijit) {
          setTopShowTitle(arijit.name.split(':')[0].toUpperCase())
          api<EventPhoto[]>(`/events/${arijit.id}/photos`)
            .then((pics) => { if (pics[0]?.photoUrl) setTopPosterUrl(photoUrl(pics[0].photoUrl)) })
            .catch(() => undefined)
        }
      })
      .catch(() => undefined)
  }, [])

  const finishIntro = useCallback(() => setShowIntro(false), [])
  const replayFullIntro = useCallback(() => {
    setIntroRunKey((k) => k + 1)
    setShowIntro(true)
  }, [])

  const featuredEvents = allEvents.slice(0, 9)

  return <>
    {showIntro && (
      <SpiderVerseIntro
        key={introRunKey}
        featuredTitle={topShowTitle}
        featuredPhotoUrl={topPosterUrl}
        onComplete={finishIntro}
      />
    )}

    {/* OPENING MOST-HYPED SHOW PROMO REEL */}
    <HypedShowShowcase events={allEvents} onReplayIntro={replayFullIntro} />

    <section className="hero">
      <div className="hero-copy">
        <span className="eyebrow sticker-badge"><Sparkles size={14} /> Festival Season 2027</span>
        <h1>
          TURN UP<br />
          THE <span className="highlight-word">NIGHT</span><br />
          <em className="funky-stroke">TOGETHER.</em>
        </h1>
        <p>From neon stadium concerts and indie showcases to comedy rooms — grab your pass, skip the chaos, and groove straight to the stage.</p>
        <div className="hero-actions">
          <Link className="button primary large" to="/events">Grab Passes <ArrowRight size={18} /></Link>
          <Link className="button secondary large" to="/register">Host a Show <Zap size={17} /></Link>
        </div>
      </div>

      <div className="hero-art">
        <HeroFestivalStage />
      </div>
    </section>

    <section className="marquee-strip" aria-label="Festival highlights">
      <div className="marquee-track">
        {[...marqueeItems, ...marqueeItems].map((item, idx) => (
          <span key={idx}><Music2 size={16} /> {item}</span>
        ))}
      </div>
    </section>

    <OrbitalArchShowcase events={allEvents} />

    <section className="section page-width">
      <div className="section-heading">
        <div>
          <span className="eyebrow sticker-badge"><Flame size={13} /> Choose Your Vibe</span>
          <h2>Ready to hit the stage?</h2>
        </div>
      </div>
      <div className="trio-grid">
        <article className="trio-card">
          <div className="portrait-frame frame-pink"><CharacterPortrait variant="dancer" /></div>
          <h3>SNAG HOT PASSES</h3>
          <p>Lock in VIP moshpit, balcony, or early-bird tiers with instant checkout and live seat locks.</p>
          <div className="trio-actions">
            <Link className="button primary" to="/events">Grab Passes <ArrowRight size={15} /></Link>
            <button type="button" className="vibe-btn" onClick={() => soundVibes.setVibe('arena-rock', true)}><Headphones size={13} /> Arena Rock Riff</button>
          </div>
        </article>
        <article className="trio-card">
          <div className="portrait-frame frame-gold"><CharacterPortrait variant="dj" /></div>
          <h3>ALL-STAR LINEUP</h3>
          <p>Explore concerts, art nights, and creator summits across Delhi, Bengaluru, and Mumbai.</p>
          <div className="trio-actions">
            <Link className="button primary" to="/events">See Lineup <ArrowRight size={15} /></Link>
            <button type="button" className="vibe-btn" onClick={() => soundVibes.setVibe('punk-pop', true)}><Headphones size={13} /> Punk Stage Surge</button>
          </div>
        </article>
        <article className="trio-card">
          <div className="portrait-frame frame-cyan"><CharacterPortrait variant="drummer" /></div>
          <h3>FLASH &amp; ENTER QR</h3>
          <p>Every booked pass gets a scannable digital QR ticket stored safely in your pocket.</p>
          <div className="trio-actions">
            <Link className="button primary" to="/tickets">My Passes <ArrowRight size={15} /></Link>
            <button type="button" className="vibe-btn" onClick={() => soundVibes.setVibe('lofi', true)}><Headphones size={13} /> Lo-Fi Sunset</button>
          </div>
        </article>
      </div>
    </section>

    <section className="section page-width">
      <div className="section-heading">
        <div>
          <span className="eyebrow sticker-badge"><TicketCheck size={13} /> Coming Up Hot</span>
          <h2>On the festival lineup</h2>
        </div>
        <Link className="text-link" to="/events">See all shows <ArrowRight size={16} /></Link>
      </div>
      {featuredEvents.length > 0 ? (
        <div className="event-grid">
          {featuredEvents.map((event, idx) => <EventCard key={event.id} event={event} index={idx} />)}
        </div>
      ) : (
        <div className="quiet-panel">Fresh headliners are loading up the stage. Check back soon!</div>
      )}
    </section>

    <section className="organizer-cta">
      <div className="organizer-cta-inner">
        <div className="cta-copy">
          <span className="eyebrow sticker-badge yellow">For Creators &amp; Promoters</span>
          <h2>GOT A SHOW<br />TO DROP?</h2>
          <p>Launch your festival page in minutes, set custom ticket tiers, track live revenue, and scan fans at the gate with lightning speed.</p>
          <Link className="button secondary large" to="/register">Start Hosting <ArrowRight size={18} /></Link>
        </div>
        <div className="cta-art">
          <JazzKeysCharacter />
        </div>
      </div>
    </section>
  </>
}
