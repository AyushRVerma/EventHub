export type VibeId = 'arena-rock' | 'punk-pop' | 'groove' | 'lofi' | 'dreamy'

export interface VibePreset {
  id: VibeId
  label: string
  mood: string
  bpm: number
}

export const VIBE_PRESETS: VibePreset[] = [
  { id: 'arena-rock', label: 'Arena Rock Riff', mood: 'Distorted power guitars', bpm: 124 },
  { id: 'punk-pop', label: 'Punk Stage Surge', mood: 'Fast palm-mute chugs', bpm: 136 },
  { id: 'groove', label: 'Festival Groove', mood: 'Heavy stadium bass', bpm: 116 },
  { id: 'lofi', label: 'Lo-Fi Sunset', mood: 'Warm mellow chords', bpm: 78 },
  { id: 'dreamy', label: 'Dreamy Synth', mood: 'Floating cosmic pads', bpm: 88 },
]

// Guitar power-chord roots (MIDI) & soothing chords
const ROCK_RIFFS: Record<'arena-rock' | 'punk-pop', number[]> = {
  // E5, E5, G5, A5 | D5, D5, B4, D5
  'arena-rock': [40, 40, 43, 45, 40, 43, 38, 43],
  // A5, A5, F5, F5 | C5, C5, G5, G5
  'punk-pop': [45, 45, 41, 41, 48, 48, 43, 43],
}

const LEAD_SOLO: number[] = [64, 67, 69, 71, 72, 71, 69, 67] // Em pentatonic shred!

const PROGRESSIONS: Record<'groove' | 'lofi' | 'dreamy', number[][]> = {
  groove: [
    [50, 53, 57, 60, 64],
    [55, 58, 62, 65, 69],
    [48, 52, 55, 58, 62],
    [53, 57, 60, 64, 67],
  ],
  lofi: [
    [53, 57, 60, 64, 67],
    [52, 55, 59, 62, 67],
    [50, 53, 57, 60, 64],
    [48, 52, 55, 59, 64],
  ],
  dreamy: [
    [55, 59, 62, 66, 69],
    [52, 55, 59, 62, 66],
    [48, 52, 55, 59, 62],
    [50, 54, 57, 61, 64],
  ],
}

type Listener = () => void

class SoundVibeEngine {
  private ctx: AudioContext | null = null
  private masterGain: GainNode | null = null
  private driveCurve: Float32Array<ArrayBuffer> | null = null
  private timer: number | null = null
  private step = 0
  private playing = false
  private currentVibe: VibeId = 'arena-rock'
  private volume = 0.85
  private listeners = new Set<Listener>()

  subscribe(listener: Listener) {
    this.listeners.add(listener)
    return () => { this.listeners.delete(listener) }
  }

  private notify() {
    this.listeners.forEach((fn) => fn())
  }

  getState() {
    return {
      playing: this.playing,
      vibe: this.currentVibe,
      volume: this.volume,
    }
  }

  private makeDistortionCurve(amount = 42): Float32Array<ArrayBuffer> {
    if (this.driveCurve) return this.driveCurve
    const samples = 1024
    const buffer = new ArrayBuffer(samples * 4)
    const curve = new Float32Array(buffer)
    const deg = Math.PI / 180
    for (let i = 0; i < samples; ++i) {
      const x = (i * 2) / samples - 1
      curve[i] = ((3 + amount) * x * 20 * deg) / (Math.PI + amount * Math.abs(x))
    }
    this.driveCurve = curve
    return curve
  }

  private ensureContext(): AudioContext | null {
    if (typeof window === 'undefined') return null
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
    if (!AudioCtx) return null
    if (!this.ctx) {
      this.ctx = new AudioCtx()
      const compressor = this.ctx.createDynamicsCompressor()
      compressor.threshold.setValueAtTime(-10, this.ctx.currentTime)
      compressor.knee.setValueAtTime(12, this.ctx.currentTime)
      compressor.ratio.setValueAtTime(6, this.ctx.currentTime)
      compressor.attack.setValueAtTime(0.005, this.ctx.currentTime)
      compressor.release.setValueAtTime(0.15, this.ctx.currentTime)

      this.masterGain = this.ctx.createGain()
      this.masterGain.gain.value = this.volume
      this.masterGain.connect(compressor)
      compressor.connect(this.ctx.destination)
    }
    if (this.ctx.state === 'suspended') {
      void this.ctx.resume()
    }
    return this.ctx
  }

  private midiToFreq(midi: number) {
    return 440 * Math.pow(2, (midi - 69) / 12)
  }

  // Crunchy distorted electric guitar power chord (root + 5th + octave)
  private playPowerChord(rootMidi: number, duration: number, peakGain = 0.24, offset = 0) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return

    const now = ctx.currentTime + offset
    const shaper = ctx.createWaveShaper()
    shaper.curve = this.makeDistortionCurve(48)
    shaper.oversample = '2x'

    const cabFilter = ctx.createBiquadFilter()
    cabFilter.type = 'lowpass'
    cabFilter.frequency.setValueAtTime(2400, now)
    cabFilter.Q.setValueAtTime(1.4, now)

    const env = ctx.createGain()
    env.gain.setValueAtTime(0.0001, now)
    env.gain.linearRampToValueAtTime(peakGain, now + 0.012)
    env.gain.exponentialRampToValueAtTime(peakGain * 0.42, now + Math.max(0.08, duration * 0.5))
    env.gain.exponentialRampToValueAtTime(0.0001, now + duration)

    const intervals = [0, 7, 12]
    intervals.forEach((semi) => {
      const osc = ctx.createOscillator()
      osc.type = 'sawtooth'
      osc.frequency.setValueAtTime(this.midiToFreq(rootMidi + semi), now)
      osc.detune.setValueAtTime(semi === 0 ? -4 : 5, now)
      osc.connect(shaper)
      osc.start(now)
      osc.stop(now + duration + 0.03)
    })

    shaper.connect(cabFilter)
    cabFilter.connect(env)
    env.connect(master)
  }

  // Screaming lead guitar accent note
  private playLeadGuitar(midi: number, duration: number, offset = 0) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime + offset
    const osc = ctx.createOscillator()
    const shaper = ctx.createWaveShaper()
    const bp = ctx.createBiquadFilter()
    const gain = ctx.createGain()

    osc.type = 'square'
    osc.frequency.setValueAtTime(this.midiToFreq(midi), now)

    shaper.curve = this.makeDistortionCurve(36)
    bp.type = 'bandpass'
    bp.frequency.setValueAtTime(1550, now)
    bp.Q.setValueAtTime(1.1, now)

    gain.gain.setValueAtTime(0.0001, now)
    gain.gain.linearRampToValueAtTime(0.14, now + 0.015)
    gain.gain.exponentialRampToValueAtTime(0.0001, now + duration)

    osc.connect(shaper)
    shaper.connect(bp)
    bp.connect(gain)
    gain.connect(master)

    osc.start(now)
    osc.stop(now + duration + 0.03)
  }

  private playWarmVoice(freq: number, duration: number, peakGain: number, type: OscillatorType, cutoff = 1200, startOffset = 0) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return

    const now = ctx.currentTime + startOffset
    const osc1 = ctx.createOscillator()
    const osc2 = ctx.createOscillator()
    const filter = ctx.createBiquadFilter()
    const gain = ctx.createGain()

    osc1.type = type
    osc2.type = 'sine'
    osc1.frequency.setValueAtTime(freq, now)
    osc2.frequency.setValueAtTime(freq, now)
    osc1.detune.setValueAtTime(5, now)
    osc2.detune.setValueAtTime(-5, now)

    filter.type = 'lowpass'
    filter.frequency.setValueAtTime(cutoff, now)
    filter.Q.setValueAtTime(0.9, now)

    gain.gain.setValueAtTime(0.0001, now)
    gain.gain.linearRampToValueAtTime(peakGain, now + Math.min(0.12, duration * 0.25))
    gain.gain.exponentialRampToValueAtTime(0.0001, now + duration)

    osc1.connect(filter)
    osc2.connect(filter)
    filter.connect(gain)
    gain.connect(master)

    osc1.start(now)
    osc2.start(now)
    osc1.stop(now + duration + 0.05)
    osc2.stop(now + duration + 0.05)
  }

  private playPunchyKick(heavy = false, offset = 0) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime + offset
    const osc = ctx.createOscillator()
    const gain = ctx.createGain()
    osc.type = 'sine'
    osc.frequency.setValueAtTime(heavy ? 155 : 120, now)
    osc.frequency.exponentialRampToValueAtTime(44, now + 0.16)
    gain.gain.setValueAtTime(heavy ? 0.52 : 0.28, now)
    gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.22)
    osc.connect(gain)
    gain.connect(master)
    osc.start(now)
    osc.stop(now + 0.24)
  }

  private playRockSnare(offset = 0) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime + offset

    // Snare noise snap
    const bufferSize = Math.floor(ctx.sampleRate * 0.14)
    const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate)
    const data = buffer.getChannelData(0)
    for (let i = 0; i < bufferSize; i++) data[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / bufferSize, 1.5)
    const noise = ctx.createBufferSource()
    noise.buffer = buffer
    const bp = ctx.createBiquadFilter()
    bp.type = 'bandpass'
    bp.frequency.setValueAtTime(2100, now)
    const nGain = ctx.createGain()
    nGain.gain.setValueAtTime(0.32, now)
    nGain.gain.exponentialRampToValueAtTime(0.0001, now + 0.14)
    noise.connect(bp)
    bp.connect(nGain)
    nGain.connect(master)
    noise.start(now)

    // Snare punch body
    const body = ctx.createOscillator()
    const bGain = ctx.createGain()
    body.type = 'triangle'
    body.frequency.setValueAtTime(195, now)
    body.frequency.exponentialRampToValueAtTime(105, now + 0.08)
    bGain.gain.setValueAtTime(0.28, now)
    bGain.gain.exponentialRampToValueAtTime(0.0001, now + 0.1)
    body.connect(bGain)
    bGain.connect(master)
    body.start(now)
    body.stop(now + 0.12)
  }

  private playHiHat(loud = false, offset = 0) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime + offset
    const bufferSize = Math.floor(ctx.sampleRate * 0.05)
    const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate)
    const data = buffer.getChannelData(0)
    for (let i = 0; i < bufferSize; i++) data[i] = (Math.random() * 2 - 1) * (1 - i / bufferSize)
    const noise = ctx.createBufferSource()
    noise.buffer = buffer
    const hp = ctx.createBiquadFilter()
    hp.type = 'highpass'
    hp.frequency.setValueAtTime(6400, now)
    const gain = ctx.createGain()
    gain.gain.setValueAtTime(loud ? 0.11 : 0.045, now)
    gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.05)
    noise.connect(hp)
    hp.connect(gain)
    gain.connect(master)
    noise.start(now)
  }

  private tick() {
    const preset = VIBE_PRESETS.find((v) => v.id === this.currentVibe) || VIBE_PRESETS[0]
    const beatSec = 60 / preset.bpm

    if (this.currentVibe === 'arena-rock' || this.currentVibe === 'punk-pop') {
      const riff = ROCK_RIFFS[this.currentVibe]
      const root = riff[this.step % riff.length]
      const beatInBar = this.step % 4

      // Driving bass root every beat + eighth chug
      this.playWarmVoice(this.midiToFreq(root - 12), beatSec * 0.85, 0.34, 'sawtooth', 520, 0)
      this.playPowerChord(root, beatSec * (this.currentVibe === 'punk-pop' ? 0.42 : 0.78), 0.24, 0)
      if (this.currentVibe === 'punk-pop' || beatInBar === 1 || beatInBar === 3) {
        this.playPowerChord(root, beatSec * 0.38, 0.18, beatSec * 0.5)
      }

      // Rock Drum Pattern: Kick on 1 & 3 (+ syncopated &), Snare slam on 2 & 4
      if (beatInBar === 0 || beatInBar === 2) {
        this.playPunchyKick(true, 0)
      }
      if (beatInBar === 2) {
        this.playPunchyKick(true, beatSec * 0.5)
      }
      if (beatInBar === 1 || beatInBar === 3) {
        this.playRockSnare(0)
      }
      this.playHiHat(true, 0)
      this.playHiHat(true, beatSec * 0.5)

      // Lead guitar solo accents every 2nd beat
      if (beatInBar === 0 || beatInBar === 2 || this.step % 8 === 7) {
        const soloNote = LEAD_SOLO[this.step % LEAD_SOLO.length]
        this.playLeadGuitar(soloNote, beatSec * 0.7, beatInBar === 0 ? 0 : beatSec * 0.5)
      }

      this.step++
      return
    }

    const chords = PROGRESSIONS[this.currentVibe]
    const barIndex = Math.floor(this.step / 4) % chords.length
    const beatInBar = this.step % 4
    const chord = chords[barIndex]

    if (beatInBar === 0) {
      const bassNote = chord[0] - 12
      this.playWarmVoice(this.midiToFreq(bassNote), beatSec * 3.8, 0.24, 'triangle', 480)
      chord.forEach((n, idx) => {
        const wave: OscillatorType = this.currentVibe === 'dreamy' ? 'sine' : 'triangle'
        const cutoff = this.currentVibe === 'lofi' ? 980 : 1550
        this.playWarmVoice(this.midiToFreq(n), beatSec * 3.7, 0.09, wave, cutoff, idx * 0.025)
      })
    }

    if (this.currentVibe === 'groove') {
      this.playPunchyKick(true, 0)
      this.playHiHat(true, beatSec * 0.5)
      if (beatInBar === 1 || beatInBar === 3) {
        this.playRockSnare(0)
        this.playWarmVoice(this.midiToFreq(chord[2] + 12), beatSec * 0.65, 0.1, 'sawtooth', 1750)
      }
    } else if (this.currentVibe === 'dreamy') {
      if (beatInBar === 1 || beatInBar === 3) {
        const bell = chord[(beatInBar + 1) % chord.length] + 12
        this.playWarmVoice(this.midiToFreq(bell), beatSec * 2.1, 0.08, 'sine', 2200)
      }
    } else if (this.currentVibe === 'lofi') {
      if (beatInBar === 0 || beatInBar === 2) this.playPunchyKick(false, 0)
      if (beatInBar === 1 || beatInBar === 3) this.playHiHat(false, 0)
      if (beatInBar === 2) {
        const melody = chord[3] + 12
        this.playWarmVoice(this.midiToFreq(melody), beatSec * 1.3, 0.075, 'sine', 1450)
      }
    }

    this.step++
  }

  private scheduleLoop() {
    if (this.timer !== null) {
      window.clearInterval(this.timer)
      this.timer = null
    }
    const preset = VIBE_PRESETS.find((v) => v.id === this.currentVibe) || VIBE_PRESETS[0]
    const intervalMs = Math.round((60 / preset.bpm) * 1000)
    this.tick()
    this.timer = window.setInterval(() => this.tick(), intervalMs)
  }

  play(vibe?: VibeId) {
    if (vibe) this.currentVibe = vibe
    const ctx = this.ensureContext()
    if (!ctx) return
    this.playing = true
    this.step = 0
    this.scheduleLoop()
    this.notify()
  }

  setVibe(vibe: VibeId, autoStart = true) {
    const changed = this.currentVibe !== vibe
    this.currentVibe = vibe
    if (autoStart) {
      this.ensureContext()
      if (!this.playing || changed) {
        this.playing = true
        this.step = 0
        this.scheduleLoop()
      }
    } else if (this.playing && changed) {
      this.step = 0
      this.scheduleLoop()
    }
    this.playTransitionChime(vibe)
    this.notify()
  }

  toggle() {
    if (this.playing) {
      this.stop()
    } else {
      this.play()
    }
  }

  stop() {
    this.playing = false
    if (this.timer !== null) {
      window.clearInterval(this.timer)
      this.timer = null
    }
    this.notify()
  }

  setVolume(val: number) {
    this.volume = Math.max(0, Math.min(1, val))
    if (this.masterGain && this.ctx) {
      this.masterGain.gain.setTargetAtTime(this.volume, this.ctx.currentTime, 0.05)
    }
    this.notify()
  }

  playTransitionChime(vibe: VibeId) {
    const ctx = this.ensureContext()
    if (!ctx || !this.masterGain) return
    if (vibe === 'arena-rock' || vibe === 'punk-pop') {
      this.playPowerChord(ROCK_RIFFS[vibe][0], 0.45, 0.16, 0)
      return
    }
    const notes = PROGRESSIONS[vibe][0]
    notes.slice(1, 4).forEach((n, i) => {
      this.playWarmVoice(this.midiToFreq(n + 12), 0.75, 0.06, 'sine', 2400, i * 0.055)
    })
  }

  private playFilteredSweep(duration: number, startHz: number, endHz: number, peak = 0.25) {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime
    const len = Math.floor(ctx.sampleRate * duration)
    const buffer = ctx.createBuffer(1, len, ctx.sampleRate)
    const data = buffer.getChannelData(0)
    for (let i = 0; i < len; i++) data[i] = Math.random() * 2 - 1
    const src = ctx.createBufferSource()
    src.buffer = buffer
    const bp = ctx.createBiquadFilter()
    bp.type = 'bandpass'
    bp.Q.setValueAtTime(1.8, now)
    bp.frequency.setValueAtTime(startHz, now)
    bp.frequency.exponentialRampToValueAtTime(endHz, now + duration)
    const gain = ctx.createGain()
    gain.gain.setValueAtTime(0.001, now)
    gain.gain.linearRampToValueAtTime(peak, now + duration * 0.35)
    gain.gain.exponentialRampToValueAtTime(0.0001, now + duration)
    src.connect(bp)
    bp.connect(gain)
    gain.connect(master)
    src.start(now)
  }

  private playIntroPop() {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime
    const osc = ctx.createOscillator()
    const g = ctx.createGain()
    osc.type = 'triangle'
    osc.frequency.setValueAtTime(210, now)
    osc.frequency.exponentialRampToValueAtTime(920, now + 0.14)
    g.gain.setValueAtTime(0.32, now)
    g.gain.exponentialRampToValueAtTime(0.0001, now + 0.22)
    osc.connect(g)
    g.connect(master)
    osc.start(now)
    osc.stop(now + 0.25)
  }

  private playSubBoom() {
    const ctx = this.ctx
    const master = this.masterGain
    if (!ctx || !master) return
    const now = ctx.currentTime
    const osc = ctx.createOscillator()
    const g = ctx.createGain()
    osc.type = 'sine'
    osc.frequency.setValueAtTime(160, now)
    osc.frequency.exponentialRampToValueAtTime(34, now + 0.55)
    g.gain.setValueAtTime(0.6, now)
    g.gain.exponentialRampToValueAtTime(0.0001, now + 0.6)
    osc.connect(g)
    g.connect(master)
    osc.start(now)
    osc.stop(now + 0.62)
  }

  /**
   * Plays timed Web Audio sound effects synced to the 5 acts of SpiderVerseIntro.
   */
  playIntroSfx(onAudioState?: (running: boolean) => void) {
    const ctx = this.ensureContext()
    const timers: number[] = []
    let stopped = false
    let muted = false

    const queue = (ms: number, fn: () => void) => {
      const id = window.setTimeout(() => {
        if (stopped || muted || !this.ctx) return
        if (this.ctx.state === 'running') {
          fn()
        } else {
          void this.ctx.resume().then(() => {
            if (!stopped && !muted && this.ctx?.state === 'running') fn()
          })
        }
      }, ms)
      timers.push(id)
    }

    // Act 1 (0.0s - 1.45s): Shaking crate ticks + riser + golden pop!
    queue(50, () => {
      this.playPunchyKick(false, 0)
      this.playFilteredSweep(0.9, 180, 950, 0.14)
    })
    queue(360, () => this.playPunchyKick(false, 0))
    queue(680, () => this.playPunchyKick(true, 0))
    queue(980, () => {
      this.playIntroPop()
      this.playHiHat(true, 0)
    })

    // Act 2 (1.45s): Screen lightning crack split!
    queue(1440, () => {
      this.playFilteredSweep(0.42, 4200, 260, 0.34)
      this.playRockSnare(0)
    })

    // Act 3 (2.52s): Energy splash & anime speedlines sweep!
    queue(2520, () => {
      this.playFilteredSweep(0.85, 300, 3200, 0.28)
      this.playPowerChord(40, 0.55, 0.18, 0.08)
    })

    // Act 4 (3.74s): Giant title slam boom!
    queue(3740, () => {
      this.playSubBoom()
      this.playRockSnare(0)
      this.playPowerChord(43, 0.65, 0.24, 0)
    })

    // Act 5 (4.86s): Starburst Finale rock fanfare!
    queue(4860, () => {
      this.playSubBoom()
      this.playPowerChord(45, 0.45, 0.22, 0)
      this.playPowerChord(48, 0.9, 0.26, 0.22)
      LEAD_SOLO.slice(0, 4).forEach((note, i) => {
        this.playWarmVoice(this.midiToFreq(note + 12), 0.7, 0.08, 'sine', 2600, i * 0.07)
      })
    })

    if (ctx) {
      const report = () => onAudioState?.(!muted && ctx.state === 'running')
      const stateCheck = () => report()
      ctx.addEventListener('statechange', stateCheck)
      void ctx.resume().then(report).catch(() => undefined)
      const fallbackCheck = window.setTimeout(() => {
        if (!stopped && ctx.state !== 'running') onAudioState?.(false)
      }, 320)
      timers.push(fallbackCheck)
      return {
        unlock: () => {
          muted = false
          void ctx.resume().then(report)
        },
        setMuted: (next: boolean) => {
          muted = next
          report()
        },
        stop: () => {
          stopped = true
          timers.forEach((t) => window.clearTimeout(t))
          ctx.removeEventListener('statechange', stateCheck)
        },
      }
    }

    return {
      unlock: () => undefined,
      setMuted: () => undefined,
      stop: () => {
        stopped = true
        timers.forEach((t) => window.clearTimeout(t))
      },
    }
  }
}

export const soundVibes = new SoundVibeEngine()
