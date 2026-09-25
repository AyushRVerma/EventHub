import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthProvider'
import type { Role } from '../types'
import { Loading } from './ui'

export function ProtectedRoute({ children, roles }: { children: ReactNode, roles?: Role[] }) {
  const auth = useAuth()
  const location = useLocation()
  if (!auth.ready) return <Loading label="Checking your session" />
  if (!auth.authenticated) {
    auth.login(`${window.location.origin}${location.pathname}${location.search}`)
    return <Loading label="Taking you to sign in" />
  }
  if (roles && !auth.hasRole(...roles)) return <Navigate to="/forbidden" replace />
  return children
}
