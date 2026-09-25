import { ShieldCheck, UserCog } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'
import { PageHeader } from '../components/ui'
import { api } from '../lib/api'
import type { Role } from '../types'

export function AdminPage() {
  const [userId, setUserId] = useState(''); const [role, setRole] = useState<Role>('ROLE_ATTENDEE'); const [busy, setBusy] = useState(false)
  const submit = async (e: React.FormEvent) => { e.preventDefault(); setBusy(true); try { const user = await api<{ name: string, email: string, role: Role }>(`/users/${userId}/role?role=${role}`, { method: 'PUT' }); toast.success(`${user.name || user.email} is now ${user.role.replace('ROLE_', '').toLowerCase()}.`); setUserId('') } catch (err) { toast.error(err instanceof Error ? err.message : 'Role update failed') } finally { setBusy(false) } }
  return <div className="page page-width"><PageHeader eyebrow="Administration" title="Access management" text="Change the application and Keycloak realm role for a known user ID." /><div className="admin-layout"><form className="form-section" onSubmit={submit}><div className="admin-title"><UserCog /><div><h2>Update user role</h2><p>The change applies to both EventHub and Keycloak. The user should sign in again to receive a fresh token.</p></div></div><div className="form-stack"><label>User UUID<input required value={userId} onChange={(e) => setUserId(e.target.value)} pattern="[0-9a-fA-F-]{36}" placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" /></label><label>New role<select value={role} onChange={(e) => setRole(e.target.value as Role)}><option value="ROLE_ATTENDEE">Attendee</option><option value="ROLE_ORGANIZER">Organizer</option><option value="ROLE_STAFF">Venue staff</option><option value="ROLE_ADMIN">Administrator</option></select></label><button className="button primary" disabled={busy}>{busy ? 'Updating…' : 'Update access'}</button></div></form><aside className="security-note"><ShieldCheck /><h3>Security note</h3><p>Administrator access is powerful. Assign it only to trusted operators. Public registration cannot create admin or staff accounts.</p></aside></div></div>
}
