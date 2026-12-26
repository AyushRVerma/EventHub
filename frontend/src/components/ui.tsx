import { AlertCircle, ArrowLeft, LoaderCircle } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

export function Loading({ label = 'Loading' }: { label?: string }) {
  return <div className="state-panel"><LoaderCircle className="spin" /><p>{label}…</p></div>
}

export function Empty({ title, text, action }: { title: string, text: string, action?: ReactNode }) {
  return <div className="state-panel"><div className="state-icon">✦</div><h3>{title}</h3><p>{text}</p>{action}</div>
}

export function ErrorState({ message, retry }: { message: string, retry?: () => void }) {
  return <div className="state-panel error"><AlertCircle /><h3>Something went sideways</h3><p>{message}</p>{retry && <button className="button secondary" onClick={retry}>Try again</button>}</div>
}

export function PageHeader({ eyebrow, title, text, action, back }: { eyebrow?: string, title: string, text?: string, action?: ReactNode, back?: string }) {
  return <div className="page-header">
    <div>{back && <Link className="back-link" to={back}><ArrowLeft size={16} /> Back</Link>}{eyebrow && <span className="eyebrow sticker-badge">{eyebrow}</span>}<h1>{title}</h1>{text && <p>{text}</p>}</div>{action}
  </div>
}

export function StatusPill({ value }: { value: string }) {
  return <span className={`status ${value.toLowerCase().replace('_', '-')}`}><i />{value.replaceAll('_', ' ')}</span>
}
