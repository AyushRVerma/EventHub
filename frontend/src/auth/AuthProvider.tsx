import Keycloak, { type KeycloakProfile } from 'keycloak-js'
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { config } from '../lib/config'
import { setTokenProvider } from '../lib/api'
import type { Role, TokenProfile } from '../types'

const keycloak = new Keycloak({
  url: config.keycloakUrl,
  realm: config.keycloakRealm,
  clientId: config.keycloakClientId,
})

interface AuthValue {
  ready: boolean
  authenticated: boolean
  profile?: TokenProfile & KeycloakProfile
  roles: Role[]
  login: (redirect?: string) => Promise<void>
  logout: () => Promise<void>
  hasRole: (...roles: Role[]) => boolean
}

const AuthContext = createContext<AuthValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const initialized = useRef(false)
  const [ready, setReady] = useState(false)
  const [authenticated, setAuthenticated] = useState(false)
  const [profile, setProfile] = useState<(TokenProfile & KeycloakProfile) | undefined>()

  useEffect(() => {
    setTokenProvider(async () => {
      if (!keycloak.authenticated) return undefined
      try { await keycloak.updateToken(30) } catch { return undefined }
      return keycloak.token
    })
    if (initialized.current) return
    initialized.current = true
    keycloak.init({
      onLoad: 'check-sso',
      pkceMethod: 'S256',
      checkLoginIframe: false,
      silentCheckSsoRedirectUri: `${window.location.origin}/silent-check-sso.html`,
      silentCheckSsoFallback: false,
    })
      .then(async (active) => {
        setAuthenticated(active)
        if (active) {
          const loaded = await keycloak.loadUserProfile().catch(() => ({} as KeycloakProfile))
          setProfile({ ...keycloak.tokenParsed, ...loaded } as TokenProfile & KeycloakProfile)
        }
      })
      .catch(() => setAuthenticated(false))
      .finally(() => setReady(true))
  }, [])

  const roles = useMemo(() => {
    const claims = keycloak.tokenParsed as TokenProfile | undefined
    const raw = [...(claims?.realm_access?.roles || []), ...(claims?.roles || [])]
    return [...new Set(raw.map((role) => role.startsWith('ROLE_') ? role : `ROLE_${role.toUpperCase()}`))]
      .filter((role): role is Role => ['ROLE_ATTENDEE', 'ROLE_ORGANIZER', 'ROLE_STAFF', 'ROLE_ADMIN'].includes(role))
  }, [authenticated])

  const login = useCallback(async (redirect?: string) => {
    await keycloak.login({ redirectUri: redirect || window.location.href })
  }, [])
  const logout = useCallback(async () => {
    await keycloak.logout({ redirectUri: window.location.origin })
  }, [])
  const hasRole = useCallback((...wanted: Role[]) => wanted.some((role) => roles.includes(role)), [roles])

  return <AuthContext.Provider value={{ ready, authenticated, profile, roles, login, logout, hasRole }}>{children}</AuthContext.Provider>
}

export const useAuth = () => {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside AuthProvider')
  return value
}
