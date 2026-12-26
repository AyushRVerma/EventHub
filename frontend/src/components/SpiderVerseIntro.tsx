import { FastForward, Volume2, VolumeX } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { soundVibes } from '../lib/soundVibes'

interface Props {
  featuredTitle?: string
  featuredPhotoUrl?: string
  onComplete: () => void
}

/**
 * High-energy comic-action / Spider-Verse inspired frontpage reveal animation with synced Web Audio SFX (on by default).
 */
export function SpiderVerseIntro({ featuredTitle = 'LIVE FEST 2027', featuredPhotoUrl, onComplete }: Props) {
  const [fadingOut, setFadingOut] = useState(false)
  const [sfxMuted, setSfxMuted] = useState(false)
  const [audioRunning, setAudioRunning] = useState(true)
  const sfxRef = useRef<{ unlock: () => void, setMuted: (m: boolean) => void, stop: () => void } | null>(null)

  useEffect(() => {
    const sfx = soundVibes.playIntroSfx((running) => setAudioRunning(running))
    sfxRef.current = sfx

    const unlockOnce = () => sfx.unlock()
    window.addEventListener('pointerdown', unlockOnce, { once: true })
    window.addEventListener('keydown', unlockOnce, { once: true })

    const fadeTimer = window.setTimeout(() => setFadingOut(true), 5600)
    const doneTimer = window.setTimeout(() => onComplete(), 6100)

    return () => {
      window.removeEventListener('pointerdown', unlockOnce)
      window.removeEventListener('keydown', unlockOnce)
      window.clearTimeout(fadeTimer)
      window.clearTimeout(doneTimer)
      sfx.stop()
    }
  }, [onComplete])

  const toggleSfx = (e: React.MouseEvent) => {
    e.stopPropagation()
    const next = !sfxMuted
    setSfxMuted(next)
    sfxRef.current?.setMuted(next)
    if (!next) sfxRef.current?.unlock()
  }

  const skip = () => {
    sfxRef.current?.stop()
    setFadingOut(true)
    window.setTimeout(onComplete, 180)
  }

  return (
    <div
      className={`sv-intro ${fadingOut ? 'is-exiting' : ''}`}
      onClick={() => sfxRef.current?.unlock()}
      role="dialog"
      aria-label="EventHub opening animation"
    >
      {/* ACT 1: Graffiti Boxes & Shaking Neon Crate */}
      <div className="sv-act sv-act-crate" aria-hidden="true">
        <div className="sv-graffiti-bg">
          <span className="graf g1">BOOM!</span>
          <span className="graf g2">LIVE!!</span>
          <span className="graf g3">DROP</span>
          <span className="graf g4">HA!</span>
          <span className="graf g5">2027</span>
        </div>
        <div className="sv-crate-stack">
          <div className="sv-box-left" />
          <div className="sv-box-right" />
          <div className="sv-crate-core">
            <div className="crate-spark s1" />
            <div className="crate-spark s2" />
            <div className="crate-lid" />
            <div className="crate-body">
              <span>EH</span>
            </div>
          </div>
        </div>
        <div className="sv-golden-pop" />
      </div>

      {/* ACT 2: Screen Vertical Crack Split */}
      <div className="sv-act sv-act-crack" aria-hidden="true">
        <div className="crack-half left" />
        <div className="crack-half right" />
        <svg viewBox="0 0 200 600" className="crack-bolt-svg" preserveAspectRatio="none">
          <polygon
            points="98,0 112,120 82,210 118,310 76,420 114,510 96,600 84,600 100,505 64,415 104,310 70,210 98,118 88,0"
            fill="#fffaf0"
          />
        </svg>
      </div>

      {/* ACT 3: Neon Green & Orange Jagged Energy Splash + Speedlines */}
      <div className="sv-act sv-act-splash" aria-hidden="true">
        <div className="sv-speedlines" />
        <div className="sv-kinetic-bg-text">RE:LIVE · HYPED · DROPPING NOW</div>
        <svg viewBox="0 0 800 500" className="sv-energy-svg" preserveAspectRatio="xMidYMid slice">
          <polygon points="400,250 180,35 320,175 400,15 480,175 620,35" fill="#22ff66" stroke="#090612" strokeWidth="6" />
          <path d="M-20 340 L180 230 L270 295 L400 190 L540 305 L660 215 L820 310 L820 360 L650 270 L535 355 L400 245 L265 345 L170 285 L-20 390 Z" fill="#ff6b2b" stroke="#090612" strokeWidth="5" />
          <rect x="372" y="120" width="56" height="270" rx="14" fill="#ffe44d" stroke="#090612" strokeWidth="6" />
          <circle cx="400" cy="145" r="22" fill="#ff5a1f" stroke="#090612" strokeWidth="5" />
        </svg>
      </div>

      {/* ACT 4: Halftone Giant Block Word Slam */}
      <div className="sv-act sv-act-slam" aria-hidden="true">
        <div className="slam-streak st1" />
        <div className="slam-streak st2" />
        <div className="slam-word-wrap">
          <strong className="slam-word">EVENTHUB</strong>
          <em className="slam-sub">2027 LINEUP!</em>
        </div>
      </div>

      {/* ACT 5: Electric Green Comic Starburst Climax */}
      <div className="sv-act sv-act-burst">
        <div className="sv-starburst-rays" aria-hidden="true" />
        <div className="sv-fly-prop prop-tl" aria-hidden="true">VIP</div>
        <div className="sv-fly-prop prop-tr" aria-hidden="true">LIVE</div>
        <div className="sv-fly-prop prop-bl" aria-hidden="true">STAGE</div>
        <div className="sv-fly-prop prop-br" aria-hidden="true">2027</div>

        <div className="sv-climax-center">
          <span className="sv-climax-tag">NOW DROPPING LIVE</span>
          {featuredPhotoUrl && (
            <div className="sv-climax-card">
              <img src={featuredPhotoUrl} alt={featuredTitle} />
            </div>
          )}
          <h1>{featuredTitle}</h1>
        </div>
      </div>

      <div className="sv-intro-controls">
        <button
          type="button"
          className={sfxMuted ? 'sv-sound-btn' : 'sv-sound-on'}
          onClick={toggleSfx}
          title={sfxMuted ? 'Unmute intro SFX' : 'Intro SFX is ON (click to mute)'}
        >
          {sfxMuted ? <><VolumeX size={14} /> SFX OFF</> : <><Volume2 size={14} /> {audioRunning ? 'SFX ON' : 'TAP FOR AUDIO'}</>}
        </button>
        <button type="button" className="sv-skip-btn" onClick={(e) => { e.stopPropagation(); skip() }}>
          Skip Intro <FastForward size={14} />
        </button>
      </div>
    </div>
  )
}
