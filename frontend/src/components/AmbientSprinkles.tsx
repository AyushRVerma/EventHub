interface SprinkleSpec {
  side: 'left' | 'right'
  offset: string
  top: string
  kind: 'star' | 'confetti' | 'dot' | 'ring'
  color: string
  size: number
  delay: string
  duration: string
  rotate: number
}

const SPRINKLES: SprinkleSpec[] = [
  // Left gutter sprinkles & stars (Gold, Tangerine Flame, Acid Lime, Mint, Cream — NO pink/blue)
  { side: 'left', offset: '2.2%', top: '12%', kind: 'star', color: '#ffe44d', size: 20, delay: '0s', duration: '6.5s', rotate: 10 },
  { side: 'left', offset: '5.5%', top: '22%', kind: 'confetti', color: '#ff5a1f', size: 18, delay: '1.1s', duration: '7.5s', rotate: -28 },
  { side: 'left', offset: '1.8%', top: '34%', kind: 'dot', color: '#a3e635', size: 10, delay: '0.5s', duration: '5.5s', rotate: 0 },
  { side: 'left', offset: '4.6%', top: '46%', kind: 'ring', color: '#ffe44d', size: 18, delay: '2.2s', duration: '8s', rotate: 14 },
  { side: 'left', offset: '2.6%', top: '58%', kind: 'star', color: '#ff5a1f', size: 16, delay: '1.6s', duration: '6.8s', rotate: -14 },
  { side: 'left', offset: '5.8%', top: '70%', kind: 'confetti', color: '#2ee59d', size: 17, delay: '0.8s', duration: '7.2s', rotate: 32 },
  { side: 'left', offset: '2.0%', top: '82%', kind: 'dot', color: '#ff8c24', size: 11, delay: '2.6s', duration: '6.2s', rotate: 0 },
  { side: 'left', offset: '4.8%', top: '91%', kind: 'star', color: '#a3e635', size: 15, delay: '1.9s', duration: '7.8s', rotate: 20 },

  // Right gutter sprinkles & stars
  { side: 'right', offset: '2.4%', top: '15%', kind: 'confetti', color: '#a3e635', size: 18, delay: '0.4s', duration: '7.4s', rotate: 26 },
  { side: 'right', offset: '5.4%', top: '26%', kind: 'star', color: '#ff5a1f', size: 22, delay: '1.5s', duration: '6.2s', rotate: -12 },
  { side: 'right', offset: '2.0%', top: '38%', kind: 'ring', color: '#2ee59d', size: 16, delay: '2.4s', duration: '8.2s', rotate: 0 },
  { side: 'right', offset: '4.9%', top: '50%', kind: 'confetti', color: '#ffe44d', size: 19, delay: '0.9s', duration: '6.9s', rotate: -34 },
  { side: 'right', offset: '2.8%', top: '62%', kind: 'star', color: '#ffe44d', size: 16, delay: '2.0s', duration: '6.5s', rotate: 18 },
  { side: 'right', offset: '5.6%', top: '74%', kind: 'dot', color: '#ff8c24', size: 11, delay: '1.2s', duration: '5.8s', rotate: 0 },
  { side: 'right', offset: '2.2%', top: '85%', kind: 'confetti', color: '#ff5a1f', size: 16, delay: '2.8s', duration: '7.6s', rotate: 15 },
  { side: 'right', offset: '4.7%', top: '93%', kind: 'star', color: '#2ee59d', size: 18, delay: '0.6s', duration: '7s', rotate: -22 },
]

/**
 * Gentle twinkling stars and colorful festival sprinkles along wide-screen side margins.
 */
export function AmbientSprinkles() {
  return (
    <div className="ambient-sprinkles" aria-hidden="true">
      {SPRINKLES.map((s, idx) => (
        <span
          key={idx}
          className={`sprinkle sprinkle-${s.kind}`}
          style={{
            [s.side]: s.offset,
            top: s.top,
            width: `${s.size}px`,
            height: `${s.kind === 'confetti' ? Math.round(s.size * 0.42) : s.size}px`,
            color: s.color,
            backgroundColor: s.kind === 'confetti' || s.kind === 'dot' ? s.color : undefined,
            borderColor: s.kind === 'ring' ? s.color : undefined,
            animationDelay: s.delay,
            animationDuration: s.duration,
            ['--sprinkle-rot' as string]: `${s.rotate}deg`,
          }}
        >
          {s.kind === 'star' && (
            <svg viewBox="0 0 24 24" width={s.size} height={s.size}>
              <path
                d="M12 1 L14.8 9.2 L23 12 L14.8 14.8 L12 23 L9.2 14.8 L1 12 L9.2 9.2 Z"
                fill="currentColor"
                stroke="#090612"
                strokeWidth="1.6"
              />
            </svg>
          )}
        </span>
      ))}
    </div>
  )
}
