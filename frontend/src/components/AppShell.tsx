import { ChartNoAxesColumn, CircleUserRound, Compass, LogOut, Menu, ScanLine, Sparkles, Ticket, X } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Link, NavLink, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthProvider'
import { initials } from '../lib/format'
import { AmbientSprinkles } from './AmbientSprinkles'
import { VibeMusicDock } from './VibeMusicDock'

const baseLinks = [{ to: '/events', label: 'Discover', icon: Compass }]

export function AppShell({ children }: { children: ReactNode }) {
  const auth = useAuth()
  const location = useLocation()
  const [open, setOpen] = useState(false)
  const links = [...baseLinks]
  if (auth.hasRole('ROLE_ATTENDEE')) links.push({ to: '/tickets', label: 'My tickets', icon: Ticket })
  if (auth.hasRole('ROLE_ORGANIZER')) links.push({ to: '/organizer', label: 'Organizer', icon: ChartNoAxesColumn })
  if (auth.hasRole('ROLE_STAFF', 'ROLE_ORGANIZER', 'ROLE_ADMIN')) links.push({ to: '/validate', label: 'Validate', icon: ScanLine })
  if (auth.hasRole('ROLE_ADMIN')) links.push({ to: '/admin', label: 'Admin', icon: CircleUserRound })

  return <div className="app-shell">
    <AmbientSprinkles />
    <header className="site-header">
      <Link className="brand" to="/">
        <span className="brand-mark"><Sparkles size={18} /></span>
        <span>Event<mark className="brand-accent">Hub</mark></span>
      </Link>
      <nav className="desktop-nav" aria-label="Primary">
        {links.map(({ to, label }) => <NavLink key={to} to={to} className={({ isActive }) => isActive ? 'active' : ''}>{label}</NavLink>)}
      </nav>
      <div className="header-actions">
        {auth.authenticated ? <>
          <span className="avatar" title={auth.profile?.email}>{initials(auth.profile?.name || auth.profile?.username)}</span>
          <button className="button ghost desktop-only" onClick={() => auth.logout()}><LogOut size={17} /> Log out</button>
        </> : <>
          <button className="button ghost desktop-only" onClick={() => auth.login(window.location.href)}>Log in</button>
          <Link className="button primary desktop-only" to="/register">Get Passes</Link>
        </>}
        <button className="icon-button mobile-menu" aria-label="Toggle menu" onClick={() => setOpen(!open)}>{open ? <X /> : <Menu />}</button>
      </div>
    </header>
    {open && <nav className="mobile-nav" aria-label="Mobile">
      {links.map(({ to, label, icon: Icon }) => <NavLink key={to} to={to} onClick={() => setOpen(false)}><Icon size={18} />{label}</NavLink>)}
      {auth.authenticated ? <button onClick={() => auth.logout()}><LogOut size={18} />Log out</button> : <>
        <button onClick={() => auth.login(window.location.href)}><CircleUserRound size={18} />Log in</button>
        <Link to="/register" onClick={() => setOpen(false)}>Create account</Link>
      </>}
    </nav>}
    <main key={location.pathname}>{children}</main>
    <footer className="poster-footer">
      <div className="footer-left">
        <div className="footer-logo-block">
          <Link className="brand" to="/">
            <span className="brand-mark"><Sparkles size={18} /></span>
            <span>Event<mark className="brand-accent">Hub</mark></span>
          </Link>
          <small>LIVE STAGES · LOUD NIGHTS · DIGITAL QR</small>
        </div>
        <p className="footer-tagline">Every festival, tour, and indie drop — pulsing under one roof.</p>
      </div>
      <div className="footer-right">
        <div className="footer-lineup-chips">
          <span>MUSIC FESTIVALS</span>
          <span>STAND-UP LIVE</span>
          <span>TECH SUMMITS</span>
          <span>INSTANT PASSES</span>
        </div>
        <span className="footer-copy">© {new Date().getFullYear()} EventHub · Made for the crowd</span>
      </div>
    </footer>
    <VibeMusicDock />
  </div>
}
