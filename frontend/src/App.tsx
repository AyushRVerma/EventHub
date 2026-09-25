import { Route, Routes } from 'react-router-dom'
import { AppShell } from './components/AppShell'
import { ProtectedRoute } from './components/ProtectedRoute'
import { AdminPage } from './pages/AdminPage'
import { EventDetailsPage } from './pages/EventDetailsPage'
import { EventsPage } from './pages/EventsPage'
import { ForbiddenPage, NotFoundPage } from './pages/StatusPages'
import { HomePage } from './pages/HomePage'
import { OrganizerDashboard } from './pages/OrganizerDashboard'
import { OrganizerEventPage } from './pages/OrganizerEventPage'
import { RegisterPage } from './pages/RegisterPage'
import { TicketDetailsPage } from './pages/TicketDetailsPage'
import { TicketsPage } from './pages/TicketsPage'
import { ValidatePage } from './pages/ValidatePage'

export function App() {
  return <AppShell><Routes>
    <Route path="/" element={<HomePage />} />
    <Route path="/events" element={<EventsPage />} />
    <Route path="/events/:eventId" element={<EventDetailsPage />} />
    <Route path="/register" element={<RegisterPage />} />
    <Route path="/tickets" element={<ProtectedRoute roles={['ROLE_ATTENDEE']}><TicketsPage /></ProtectedRoute>} />
    <Route path="/tickets/:ticketId" element={<ProtectedRoute roles={['ROLE_ATTENDEE']}><TicketDetailsPage /></ProtectedRoute>} />
    <Route path="/organizer" element={<ProtectedRoute roles={['ROLE_ORGANIZER']}><OrganizerDashboard /></ProtectedRoute>} />
    <Route path="/organizer/events/new" element={<ProtectedRoute roles={['ROLE_ORGANIZER']}><OrganizerEventPage create /></ProtectedRoute>} />
    <Route path="/organizer/events/:eventId" element={<ProtectedRoute roles={['ROLE_ORGANIZER']}><OrganizerEventPage /></ProtectedRoute>} />
    <Route path="/validate" element={<ProtectedRoute roles={['ROLE_STAFF', 'ROLE_ORGANIZER', 'ROLE_ADMIN']}><ValidatePage /></ProtectedRoute>} />
    <Route path="/admin" element={<ProtectedRoute roles={['ROLE_ADMIN']}><AdminPage /></ProtectedRoute>} />
    <Route path="/forbidden" element={<ForbiddenPage />} />
    <Route path="*" element={<NotFoundPage />} />
  </Routes></AppShell>
}
