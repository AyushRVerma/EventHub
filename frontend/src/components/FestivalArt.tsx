import { useState } from 'react'
import { soundVibes, VIBE_PRESETS } from '../lib/soundVibes'

/**
 * Interactive animated festival stage illustration inspired by pop-folk music posters:
 * sunburst halo, swirling clouds, bouncing speaker towers, waving flags, and 3 grooving characters.
 */
export function HeroFestivalStage() {
  const [turboBeat, setTurboBeat] = useState(false)
  const [popCount, setPopCount] = useState(0)

  const triggerBeat = () => {
    const nextCount = popCount + 1
    setTurboBeat((prev) => !prev)
    setPopCount(nextCount)
    const nextVibe = VIBE_PRESETS[nextCount % VIBE_PRESETS.length]
    soundVibes.setVibe(nextVibe.id, true)
  }

  return (
    <div
      className={`festival-stage ${turboBeat ? 'turbo-beat' : ''}`}
      onClick={triggerBeat}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); triggerBeat() } }}
      title="Click stage to toggle turbo groove!"
      aria-label="Interactive animated festival stage illustration. Click to toggle turbo beat."
    >
      <div className="stage-sticker sticker-top">
        {turboBeat ? '⚡ TURBO GROOVE ON!' : '#LIVE_TONIGHT!!!'}
      </div>
      <div className="stage-sticker sticker-bottom">
        {popCount > 0 ? `🎵 ${VIBE_PRESETS[popCount % VIBE_PRESETS.length].label.toUpperCase()} x${popCount}` : 'CLICK STAGE TO PLAY VIBE'}
      </div>

      <svg viewBox="0 0 640 520" className="stage-svg" aria-hidden="true">
        <defs>
          <radialGradient id="sunHalo" cx="50%" cy="46%" r="48%">
            <stop offset="0%" stopColor="#ffe44d" stopOpacity="0.98" />
            <stop offset="68%" stopColor="#ff9f1c" stopOpacity="0.88" />
            <stop offset="100%" stopColor="#ff5a1f" stopOpacity="0" />
          </radialGradient>
          <linearGradient id="stageGlow" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#291c12" />
            <stop offset="100%" stopColor="#16100b" />
          </linearGradient>
          <linearGradient id="cloudGrad" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stopColor="#ff5a1f" />
            <stop offset="100%" stopColor="#b45309" />
          </linearGradient>
          <pattern id="halftone" width="12" height="12" patternUnits="userSpaceOnUse">
            <circle cx="3" cy="3" r="1.6" fill="#ff5a1f" fillOpacity="0.22" />
          </pattern>
        </defs>

        {/* Backdrop & Halftone */}
        <rect x="16" y="16" width="608" height="488" rx="34" fill="url(#stageGlow)" stroke="#090612" strokeWidth="5" />
        <rect x="20" y="20" width="600" height="480" rx="30" fill="url(#halftone)" />

        {/* Pulsing Sunburst Circle (GZAO poster inspiration) */}
        <g className="anim-sun">
          <circle cx="320" cy="215" r="165" fill="url(#sunHalo)" />
          <circle cx="320" cy="215" r="126" fill="#ffe44d" stroke="#090612" strokeWidth="4" />
        </g>

        {/* Swirling Festival Clouds */}
        <g className="anim-cloud-left">
          <path d="M55 155 C75 110, 140 120, 145 150 C175 145, 195 175, 165 190 L65 190 C38 190, 35 162, 55 155 Z" fill="url(#cloudGrad)" stroke="#090612" strokeWidth="3.5" />
          <path d="M88 165 Q102 148 118 162" fill="none" stroke="#ffe44d" strokeWidth="3.5" strokeLinecap="round" />
        </g>
        <g className="anim-cloud-right">
          <path d="M470 112 C492 75, 550 85, 554 115 C580 110, 598 136, 570 150 L480 150 C452 150, 448 122, 470 112 Z" fill="#a3e635" stroke="#090612" strokeWidth="3.5" />
          <path d="M498 125 Q518 106 534 122" fill="none" stroke="#090612" strokeWidth="3" strokeLinecap="round" />
        </g>

        {/* Waving Festival Flag (HOI poster inspiration) */}
        <g className="anim-flag">
          <line x1="468" y1="68" x2="468" y2="230" stroke="#ffe44d" strokeWidth="5" strokeLinecap="round" />
          <path d="M470 72 Q515 60 554 80 Q522 104 556 125 Q512 115 470 132 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="3.5" />
          <path d="M484 86 L530 92 L526 112 L484 115 Z" fill="#ffe44d" stroke="#090612" strokeWidth="2.5" />
        </g>

        {/* Floating Music Notes & Starbursts */}
        <g className="anim-note-1">
          <path d="M185 88 L185 52 L212 46 L212 80" fill="none" stroke="#a3e635" strokeWidth="5" strokeLinecap="round" strokeLinejoin="round" />
          <circle cx="179" cy="88" r="8" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
          <circle cx="206" cy="80" r="8" fill="#ffe44d" stroke="#090612" strokeWidth="2.5" />
        </g>
        <g className="anim-note-2">
          <polygon points="410,66 417,82 434,84 421,95 425,112 410,102 395,112 399,95 386,84 403,82" fill="#ffe44d" stroke="#090612" strokeWidth="3" />
        </g>

        {/* Left Giant Speaker Tower */}
        <g className="anim-speaker-left">
          <polygon points="40,260 95,235 150,260" fill="#ff5a1f" stroke="#090612" strokeWidth="4" />
          <rect x="46" y="260" width="98" height="175" rx="14" fill="#271e16" stroke="#090612" strokeWidth="4" />
          <circle cx="95" cy="312" r="32" fill="#16100b" stroke="#a3e635" strokeWidth="4" />
          <circle cx="95" cy="312" r="17" className="speaker-cone" fill="#ff5a1f" stroke="#ffe44d" strokeWidth="3" />
          <circle cx="95" cy="388" r="36" fill="#16100b" stroke="#ffe44d" strokeWidth="4" />
          <circle cx="95" cy="388" r="19" className="speaker-cone" fill="#a3e635" stroke="#090612" strokeWidth="3" />
          {/* Lightning Sparks */}
          <polygon points="154,290 176,278 166,302 184,306 156,326 164,306" fill="#ffe44d" stroke="#090612" strokeWidth="2.5" />
        </g>

        {/* Right Giant Speaker Tower */}
        <g className="anim-speaker-right">
          <polygon points="490,260 545,235 600,260" fill="#ff6b2b" stroke="#090612" strokeWidth="4" />
          <rect x="496" y="260" width="98" height="175" rx="14" fill="#271e16" stroke="#090612" strokeWidth="4" />
          <circle cx="545" cy="312" r="32" fill="#16100b" stroke="#ff5a1f" strokeWidth="4" />
          <circle cx="545" cy="312" r="17" className="speaker-cone" fill="#ffe44d" stroke="#090612" strokeWidth="3" />
          <circle cx="545" cy="388" r="36" fill="#16100b" stroke="#a3e635" strokeWidth="4" />
          <circle cx="545" cy="388" r="19" className="speaker-cone" fill="#ff5a1f" stroke="#ffe44d" strokeWidth="3" />
          <polygon points="486,290 464,278 474,302 456,306 484,326 476,306" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
        </g>

        {/* Stage Floor Deck */}
        <path d="M28 426 Q320 398 612 426 L612 492 Q320 498 28 492 Z" fill="#1d1145" stroke="#090612" strokeWidth="4" />

        {/* CHARACTER 1 (LEFT): Grooving Pop Dancer */}
        <g className="char-dancer">
          {/* Body / Stylized Jacket */}
          <path d="M188 228 C165 268, 162 340, 178 398 L228 398 C236 340, 232 268, 214 228 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="4" />
          <path d="M192 252 L214 290 L185 330" fill="none" stroke="#ffe44d" strokeWidth="4" strokeLinecap="round" />
          {/* Raised Pointing Arm */}
          <g className="char-arm-up">
            <path d="M214 238 Q250 205 248 156" fill="none" stroke="#ffcf9e" strokeWidth="13" strokeLinecap="round" />
            <path d="M214 238 Q250 205 248 156" fill="none" stroke="#090612" strokeWidth="3.5" strokeLinecap="round" strokeDasharray="1 0" opacity="0.25" />
            <circle cx="248" cy="152" r="9" fill="#ffcf9e" stroke="#090612" strokeWidth="3" />
          </g>
          {/* Head + Twin Hair Buns */}
          <circle cx="177" cy="176" r="14" fill="#1f1710" stroke="#090612" strokeWidth="3.5" />
          <circle cx="222" cy="176" r="14" fill="#1f1710" stroke="#090612" strokeWidth="3.5" />
          <circle cx="200" cy="196" r="24" fill="#ffcf9e" stroke="#090612" strokeWidth="3.5" />
          {/* Hair Bangs */}
          <path d="M176 192 C180 168, 222 168, 224 192 C214 180, 188 180, 176 192 Z" fill="#1f1710" stroke="#090612" strokeWidth="3" />
          {/* Cool Cat-Eye Shades */}
          <polygon points="183,195 198,193 195,204 185,204" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
          <polygon points="203,193 218,195 215,204 205,204" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
          <path d="M193 211 Q201 217 208 210" fill="none" stroke="#ff5a1f" strokeWidth="3" strokeLinecap="round" />
        </g>

        {/* CHARACTER 3 (RIGHT): Neon Drummer */}
        <g className="char-drummer">
          {/* Body */}
          <path d="M402 246 C388 292, 392 348, 408 386 L468 386 C476 340, 468 282, 444 246 Z" fill="#14b8a6" stroke="#090612" strokeWidth="4" />
          <circle cx="430" cy="285" r="8" fill="#ffe44d" stroke="#090612" strokeWidth="2.5" />
          {/* Crown Cap + Headphones */}
          <circle cx="426" cy="212" r="24" fill="#ffcf9e" stroke="#090612" strokeWidth="3.5" />
          <polygon points="402,196 410,164 426,184 444,162 452,196" fill="#1f1710" stroke="#090612" strokeWidth="3.5" />
          <path d="M399 212 C399 175, 453 175, 453 212" fill="none" stroke="#ff5a1f" strokeWidth="6" />
          <rect x="394" y="203" width="11" height="22" rx="5" fill="#ff5a1f" stroke="#090612" strokeWidth="3" />
          <rect x="447" y="203" width="11" height="22" rx="5" fill="#ff5a1f" stroke="#090612" strokeWidth="3" />
          {/* Shades */}
          <rect x="410" y="207" width="14" height="9" rx="3" fill="#090612" />
          <rect x="428" y="207" width="14" height="9" rx="3" fill="#090612" />
          {/* Festival Drum & Bouncing Sticks */}
          <g className="anim-drumsticks">
            <line x1="398" y1="305" x2="365" y2="355" stroke="#ffe44d" strokeWidth="5" strokeLinecap="round" />
            <line x1="452" y1="302" x2="412" y2="355" stroke="#ffe44d" strokeWidth="5" strokeLinecap="round" />
          </g>
          <ellipse cx="395" cy="368" rx="46" ry="20" fill="#ffe44d" stroke="#090612" strokeWidth="4" />
          <path d="M349 368 L349 418 Q395 436 441 418 L441 368" fill="#ff6b2b" stroke="#090612" strokeWidth="4" />
          <ellipse cx="395" cy="368" rx="34" ry="12" fill="#fffaf0" stroke="#090612" strokeWidth="2.5" />
        </g>

        {/* CHARACTER 2 (CENTER FRONT): DJ Shadez & Curved Neon Turntable */}
        <g className="char-dj">
          {/* Torso */}
          <path d="M278 242 C258 292, 260 350, 274 398 L368 398 C378 345, 376 286, 355 242 Z" fill="#ff7a18" stroke="#090612" strokeWidth="4" />
          {/* Lightning Emblem */}
          <polygon points="322,276 306,304 322,304 314,332 340,298 324,298" fill="#ffe44d" stroke="#090612" strokeWidth="3" />
          {/* Head + Backward Pink Cap */}
          <circle cx="318" cy="196" r="28" fill="#ffcf9e" stroke="#090612" strokeWidth="4" />
          <path d="M292 182 C296 150, 344 150, 346 184 L366 178 L362 192 L292 188 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="3.5" />
          {/* Funky Lightning Bolt Glasses */}
          <rect x="296" y="188" width="19" height="14" rx="4" fill="#090612" stroke="#ffe44d" strokeWidth="2.5" />
          <rect x="320" y="188" width="19" height="14" rx="4" fill="#090612" stroke="#ffe44d" strokeWidth="2.5" />
          <line x1="302" y1="195" x2="310" y2="195" stroke="#a3e635" strokeWidth="3" strokeLinecap="round" />
          <line x1="326" y1="195" x2="334" y2="195" stroke="#a3e635" strokeWidth="3" strokeLinecap="round" />
          {/* Cheeky Smile */}
          <path d="M308 212 Q320 220 330 210" fill="none" stroke="#090612" strokeWidth="3.5" strokeLinecap="round" />

          {/* Curved Neon Turntable Deck (HOI center motif) */}
          <g className="anim-turntable">
            <path d="M210 412 Q320 356 430 412 L416 462 Q320 418 224 462 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="4" />
            <ellipse cx="266" cy="414" rx="32" ry="18" fill="#ffe44d" stroke="#090612" strokeWidth="3" />
            <ellipse cx="266" cy="414" rx="14" ry="8" className="vinyl-spin" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
            <ellipse cx="374" cy="414" rx="32" ry="18" fill="#ffe44d" stroke="#090612" strokeWidth="3" />
            <ellipse cx="374" cy="414" rx="14" ry="8" className="vinyl-spin" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
            {/* DJ Oversized Scratching Hands (Jazz Hands / HOI combo!) */}
            <path d="M266 335 Q282 375 268 408" fill="none" stroke="#ffcf9e" strokeWidth="14" strokeLinecap="round" />
            <path d="M372 335 Q358 375 372 408" fill="none" stroke="#ffcf9e" strokeWidth="14" strokeLinecap="round" />
            <circle cx="268" cy="408" r="11" fill="#ffcf9e" stroke="#090612" strokeWidth="3" />
            <circle cx="372" cy="408" r="11" fill="#ffcf9e" stroke="#090612" strokeWidth="3" />
          </g>
        </g>
      </svg>
    </div>
  )
}

/**
 * Three illustrated character portraits mirroring Image 1's 3-panel showcase row.
 */
export function CharacterPortrait({ variant }: { variant: 'dancer' | 'dj' | 'drummer' }) {
  if (variant === 'dancer') {
    return (
      <svg viewBox="0 0 180 180" className="portrait-svg" aria-hidden="true">
        <rect width="180" height="180" rx="20" fill="#23180f" />
        <circle cx="90" cy="92" r="64" fill="#ff5a1f" opacity="0.24" />
        <path d="M46 180 C50 130, 130 130, 134 180 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="4" />
        <circle cx="58" cy="64" r="16" fill="#1e1610" stroke="#090612" strokeWidth="3.5" />
        <circle cx="122" cy="64" r="16" fill="#1e1610" stroke="#090612" strokeWidth="3.5" />
        <circle cx="90" cy="86" r="30" fill="#ffcf9e" stroke="#090612" strokeWidth="4" />
        <path d="M60 80 C68 50, 114 50, 120 80 C105 68, 76 68, 60 80 Z" fill="#1e1610" stroke="#090612" strokeWidth="3" />
        <polygon points="69,84 87,82 84,96 71,96" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
        <polygon points="93,82 111,84 109,96 96,96" fill="#a3e635" stroke="#090612" strokeWidth="2.5" />
        <path d="M80 103 Q90 112 100 102" fill="none" stroke="#ff5a1f" strokeWidth="3.5" strokeLinecap="round" />
        <polygon points="145,28 150,40 162,41 152,49 155,61 145,54 135,61 138,49 128,41 140,40" fill="#ffe44d" stroke="#090612" strokeWidth="2.5" />
      </svg>
    )
  }

  if (variant === 'dj') {
    return (
      <svg viewBox="0 0 180 180" className="portrait-svg" aria-hidden="true">
        <rect width="180" height="180" rx="20" fill="#1f2414" />
        <circle cx="90" cy="94" r="64" fill="#ffe44d" opacity="0.22" />
        <path d="M44 180 C48 128, 132 128, 136 180 Z" fill="#ff7a18" stroke="#090612" strokeWidth="4" />
        <circle cx="90" cy="92" r="31" fill="#ffcf9e" stroke="#090612" strokeWidth="4" />
        <path d="M58 76 C62 42, 118 42, 122 76 L142 69 L136 85 L58 82 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="3.5" />
        <rect x="65" y="84" width="22" height="16" rx="4" fill="#090612" stroke="#ffe44d" strokeWidth="2.5" />
        <rect x="93" y="84" width="22" height="16" rx="4" fill="#090612" stroke="#ffe44d" strokeWidth="2.5" />
        <path d="M72 92 L80 92 M100 92 L108 92" stroke="#a3e635" strokeWidth="3" strokeLinecap="round" />
        <path d="M78 110 Q90 120 104 108" fill="none" stroke="#090612" strokeWidth="3.5" strokeLinecap="round" />
      </svg>
    )
  }

  return (
    <svg viewBox="0 0 180 180" className="portrait-svg" aria-hidden="true">
      <rect width="180" height="180" rx="20" fill="#241a10" />
      <circle cx="90" cy="94" r="64" fill="#a3e635" opacity="0.2" />
      <path d="M44 180 C50 130, 130 130, 136 180 Z" fill="#14b8a6" stroke="#090612" strokeWidth="4" />
      <circle cx="90" cy="94" r="30" fill="#ffcf9e" stroke="#090612" strokeWidth="4" />
      <polygon points="62,76 70,38 90,62 110,36 118,76" fill="#1e1610" stroke="#090612" strokeWidth="3.5" />
      <path d="M56 94 C56 50, 124 50, 124 94" fill="none" stroke="#ff5a1f" strokeWidth="7" />
      <rect x="49" y="82" width="13" height="26" rx="6" fill="#ff5a1f" stroke="#090612" strokeWidth="3" />
      <rect x="118" y="82" width="13" height="26" rx="6" fill="#ff5a1f" stroke="#090612" strokeWidth="3" />
      <rect x="69" y="89" width="17" height="11" rx="3" fill="#090612" />
      <rect x="94" y="89" width="17" height="11" rx="3" fill="#090612" />
      <path d="M80 112 Q90 119 101 111" fill="none" stroke="#090612" strokeWidth="3" strokeLinecap="round" />
    </svg>
  )
}

/**
 * Inspired by Image 4 ("Good Jazz" character playing curving keyboard with oversized expressive hands).
 */
export function JazzKeysCharacter() {
  return (
    <svg viewBox="0 0 360 300" className="jazz-svg" aria-hidden="true">
      <rect x="8" y="8" width="344" height="284" rx="28" fill="#14532d" stroke="#090612" strokeWidth="4" />
      {/* Curved Keyboard Arc */}
      <g className="anim-keys">
        <path d="M220 290 Q245 170 352 105 L352 290 Z" fill="#fffaf0" stroke="#090612" strokeWidth="3.5" />
        <path d="M252 190 L330 160 M240 225 L340 202 M230 260 L345 246" stroke="#14532d" strokeWidth="4" />
        <polygon points="274,174 316,158 320,170 278,186" fill="#0c2916" />
        <polygon points="256,214 306,202 310,214 260,226" fill="#0c2916" />
        <polygon points="244,252 298,244 301,256 247,264" fill="#0c2916" />
      </g>
      {/* Groovy Stylized Character */}
      <g className="char-jazz">
        <path d="M80 288 L112 130 L196 142 L182 288 Z" fill="#ffc928" stroke="#090612" strokeWidth="4" />
        <path d="M112 130 L68 205 L105 220 L134 156" fill="#ffd94a" stroke="#090612" strokeWidth="3.5" />
        {/* Expressive Oversized Hands */}
        <path d="M74 205 C50 222, 46 260, 62 276 C75 288, 128 282, 134 252 C140 232, 122 206, 98 204 Z" fill="#ff5412" stroke="#090612" strokeWidth="3.5" />
        <path d="M174 162 C202 152, 232 165, 240 185 C244 198, 222 212, 198 204 Z" fill="#ff5412" stroke="#090612" strokeWidth="3.5" />
        {/* Geometric Smiling Head */}
        <rect x="136" y="42" width="52" height="62" rx="14" transform="rotate(6 162 73)" fill="#ff5412" stroke="#090612" strokeWidth="4" />
        <circle cx="132" cy="72" r="9" fill="#ff5412" stroke="#090612" strokeWidth="3" />
        <polygon points="151,58 164,58 164,66 155,66 155,74 151,74" fill="#ffe44d" />
        <polygon points="171,58 184,58 184,66 175,66 175,74 171,74" fill="#ffe44d" />
        <path d="M150 86 Q168 96 181 84" fill="none" stroke="#ffe44d" strokeWidth="4.5" strokeLinecap="round" />
      </g>
    </svg>
  )
}

/**
 * Unique poster artwork on each EventCard inspired by all 4 uploaded images.
 */
export function EventPosterMotif({ seed }: { seed: number }) {
  const variant = Math.abs(seed) % 4

  if (variant === 0) {
    // Pink Cloud + Flowing Ribbons (Image 3 - Dan Tinh)
    return (
      <svg viewBox="0 0 320 200" className="card-motif-svg" aria-hidden="true">
        <path d="M-10 180 Q90 95 210 135 T335 35" fill="none" stroke="#ff7ec3" strokeWidth="22" opacity="0.35" />
        <path d="M-10 155 Q110 75 215 115 T335 20" fill="none" stroke="#fffaf0" strokeWidth="3" opacity="0.5" />
        <line x1="65" y1="18" x2="225" y2="150" stroke="#090612" strokeWidth="10" strokeLinecap="round" />
        <circle cx="235" cy="158" r="34" fill="#ff5a1f" stroke="#090612" strokeWidth="6" />
        <circle cx="235" cy="158" r="21" fill="#fffaf0" opacity="0.22" />
        <path d="M160 66 C175 44, 212 48, 216 68 C236 66, 246 84, 224 92 L166 92 C148 92, 146 72, 160 66 Z" fill="#fffaf0" stroke="#090612" strokeWidth="3" />
      </svg>
    )
  }

  if (variant === 1) {
    // Yellow Sunburst + Festival Boombox (Image 2 - GZAO)
    return (
      <svg viewBox="0 0 320 200" className="card-motif-svg" aria-hidden="true">
        <circle cx="165" cy="100" r="72" fill="#ffe44d" stroke="#090612" strokeWidth="4" />
        <rect x="34" y="92" width="52" height="84" rx="10" transform="rotate(-12 60 134)" fill="#a3e635" stroke="#090612" strokeWidth="3.5" />
        <circle cx="58" cy="122" r="13" fill="#090612" />
        <circle cx="62" cy="154" r="13" fill="#ff5a1f" stroke="#090612" strokeWidth="2.5" />
        <polygon points="265,36 272,52 288,54 276,65 279,82 265,73 251,82 254,65 242,54 258,52" fill="#ff5a1f" stroke="#090612" strokeWidth="3" />
      </svg>
    )
  }

  if (variant === 2) {
    // Cobalt Piano Arc + Tangerine Hand Groove (Image 4 - Good Jazz)
    return (
      <svg viewBox="0 0 320 200" className="card-motif-svg" aria-hidden="true">
        <path d="M185 200 Q210 100 320 55 L320 200 Z" fill="#fffaf0" stroke="#090612" strokeWidth="3.5" />
        <path d="M210 130 L300 104 M200 165 L312 148" stroke="#166534" strokeWidth="3.5" />
        <polygon points="236,118 280,104 284,114 240,128" fill="#14110e" />
        <polygon points="224,154 274,144 277,154 227,164" fill="#14110e" />
        <circle cx="96" cy="96" r="46" fill="#ffc928" stroke="#090612" strokeWidth="4" />
        <path d="M74 96 Q96 122 118 96" fill="none" stroke="#ff5412" strokeWidth="7" strokeLinecap="round" />
      </svg>
    )
  }

  // Vinyl Turntable + Festival Flags (Image 1 - HOI)
  return (
    <svg viewBox="0 0 320 200" className="card-motif-svg" aria-hidden="true">
      <circle cx="160" cy="106" r="64" fill="#16100b" stroke="#a3e635" strokeWidth="4" />
      <circle cx="160" cy="106" r="38" fill="none" stroke="#ff5a1f" strokeWidth="3" strokeDasharray="10 6" />
      <circle cx="160" cy="106" r="18" fill="#ffe44d" stroke="#090612" strokeWidth="3" />
      <path d="M35 45 L75 38 L70 68 L35 72 Z" fill="#ff5a1f" stroke="#090612" strokeWidth="3" />
      <polygon points="266,34 252,58 268,58 260,82 284,50 268,50" fill="#ffe44d" stroke="#090612" strokeWidth="2.5" />
    </svg>
  )
}
