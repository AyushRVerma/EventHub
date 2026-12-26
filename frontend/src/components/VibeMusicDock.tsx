import { Disc3, Music2, Pause, Play, Volume2, VolumeX } from 'lucide-react'
import { useEffect, useState } from 'react'
import { soundVibes, VIBE_PRESETS, type VibeId } from '../lib/soundVibes'

export function VibeMusicDock() {
  const [state, setState] = useState(() => soundVibes.getState())
  const [expanded, setExpanded] = useState(false)

  useEffect(() => soundVibes.subscribe(() => setState(soundVibes.getState())), [])

  const activePreset = VIBE_PRESETS.find((v) => v.id === state.vibe) || VIBE_PRESETS[0]

  return (
    <div className={`vibe-dock ${state.playing ? 'is-playing' : ''}`} aria-label="Soothing Vibe Music Player">
      {expanded && (
        <div className="vibe-dock-drawer">
          <div className="vibe-drawer-head">
            <span><Disc3 size={15} className={state.playing ? 'spin' : ''} /> Pick Your Soothing Vibe</span>
            <label className="vibe-vol" aria-label="Music volume">
              {state.volume === 0 ? <VolumeX size={14} /> : <Volume2 size={14} />}
              <input
                type="range"
                min={0}
                max={1}
                step={0.05}
                value={state.volume}
                onChange={(e) => soundVibes.setVolume(Number(e.target.value))}
              />
            </label>
          </div>
          <div className="vibe-pills">
            {VIBE_PRESETS.map((preset) => (
              <button
                key={preset.id}
                type="button"
                className={state.vibe === preset.id ? 'active' : ''}
                onClick={() => soundVibes.setVibe(preset.id as VibeId, true)}
              >
                <b>{preset.label}</b>
                <small>{preset.mood}</small>
              </button>
            ))}
          </div>
        </div>
      )}

      <div className="vibe-dock-bar">
        <button
          type="button"
          className="vibe-play-btn"
          onClick={() => soundVibes.toggle()}
          aria-label={state.playing ? 'Pause vibe music' : 'Play vibe music'}
          title={state.playing ? 'Pause music' : 'Play soothing vibe music'}
        >
          {state.playing ? <Pause size={15} /> : <Play size={15} />}
        </button>

        <button
          type="button"
          className="vibe-label-btn"
          onClick={() => setExpanded((e) => !e)}
          title="Click to switch soothing music vibes"
        >
          <span className="vibe-mini-eq" aria-hidden="true">
            <i />
            <i />
            <i />
            <i />
          </span>
          <span className="vibe-text">
            <b>{activePreset.label}</b>
            <small>{state.playing ? 'Playing vibe · Switch' : 'Music off · Tap vibe'}</small>
          </span>
          <Music2 size={15} />
        </button>
      </div>
    </div>
  )
}
