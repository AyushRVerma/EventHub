import { ArrowLeft, LockKeyhole } from 'lucide-react'
import { Link } from 'react-router-dom'

export function ForbiddenPage() { return <div className="status-page"><LockKeyhole /><span className="eyebrow">403 · Access limited</span><h1>This space belongs to another role.</h1><p>Your account is signed in, but it does not have permission to open this page.</p><Link className="button primary" to="/"><ArrowLeft size={17} /> Return home</Link></div> }
export function NotFoundPage() { return <div className="status-page"><span className="big-number">404</span><span className="eyebrow">Lost, but not for long</span><h1>That page isn't on the guest list.</h1><p>The link may have changed or the page may no longer exist.</p><Link className="button primary" to="/events">Browse events</Link></div> }
